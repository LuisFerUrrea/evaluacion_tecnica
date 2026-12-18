package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.client.InterbankPaymentStub;
import com.ias.evaluacion_tecnica.client.InterbankPaymentStub.Behavior;
import com.ias.evaluacion_tecnica.client.NetworkPaymentStatus;
import com.ias.evaluacion_tecnica.dto.TransferRequest;
import com.ias.evaluacion_tecnica.model.Movement;
import com.ias.evaluacion_tecnica.model.Transfer;
import com.ias.evaluacion_tecnica.model.TransferStatus;
import com.ias.evaluacion_tecnica.repository.AccountRepository;
import com.ias.evaluacion_tecnica.repository.MovementRepository;
import com.ias.evaluacion_tecnica.repository.TransferRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "interbank.mode=stub",
        "interbank.dispatcher.enabled=false",
        "interbank.dispatcher.initial-backoff=0s",
        "interbank.dispatcher.max-attempts=4",
        "interbank.read-timeout=200ms"
})
class TransferDispatcherIntegrationTest {

    private static final String CLIENT_ID = "EMP-2001";
    private static final String ACCOUNT = "5020000019";
    private static final BigDecimal AMOUNT = new BigDecimal("10000");
    private static final BigDecimal GMF = new BigDecimal("40");

    @Autowired
    private TransferService transferService;
    @Autowired
    private TransferDispatcher dispatcher;
    @Autowired
    private TransferDispatchStateService stateService;
    @Autowired
    private InterbankPaymentStub stub;
    @Autowired
    private TransferRepository transferRepository;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private MovementRepository movementRepository;

    @BeforeEach
    void resetStub() {
        stub.reset(Behavior.ACCEPT);
    }

    private String registerTransfer() {
        TransferRequest request = new TransferRequest(ACCOUNT, "0071", "31877250", "CC", "1036654321",
                "Juan Perez", AMOUNT);
        return transferService.createTransfer(CLIENT_ID, UUID.randomUUID().toString(), request).response().id();
    }

    private Transfer reload(String id) {
        return transferRepository.findById(id).orElseThrow();
    }

    private BigDecimal balance() {
        return accountRepository.findById(ACCOUNT).orElseThrow().getAccountingBalance();
    }

    private List<Movement> movementsFor(Transfer transfer, String type) {
        return movementRepository.findAll().stream()
                .filter(m -> transfer.getExternalReference().equals(m.getReference()) && type.equals(m.getType()))
                .toList();
    }

    @Test
    void shouldGenerateStableAlphanumericReferenceOfAtMostTwentyCharacters() {
        Transfer transfer = reload(registerTransfer());

        assertThat(transfer.getNetworkReference()).matches("[A-Z0-9]{1,20}");
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REGISTRADA);
        assertThat(stub.sentReferences()).isEmpty();
    }

    @Test
    void shouldApplyTransferWhenNetworkAccepts() {
        String id = registerTransfer();

        dispatcher.process(id);

        Transfer transfer = reload(id);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.APLICADA);
        assertThat(transfer.isReversed()).isFalse();
        assertThat(stub.sentReferences()).containsExactly(transfer.getNetworkReference());
    }

    @Test
    void shouldRejectAndReverseAmountAndGmfInSeparateCreditMovements() {
        BigDecimal initial = balance();
        String id = registerTransfer();
        assertThat(balance()).isEqualByComparingTo(initial.subtract(AMOUNT).subtract(GMF));
        stub.setDefaultBehavior(Behavior.REJECT);

        dispatcher.process(id);

        Transfer transfer = reload(id);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.RECHAZADA);
        assertThat(transfer.isReversed()).isTrue();
        assertThat(balance()).isEqualByComparingTo(initial);
        List<Movement> credits = movementsFor(transfer, "CREDITO");
        assertThat(credits).hasSize(2);
        assertThat(credits).anySatisfy(m -> {
            assertThat(m.getConcept()).isEqualTo("REVERSO TRANSFERENCIA RECHAZADA");
            assertThat(m.getAmount()).isEqualByComparingTo(AMOUNT);
        });
        assertThat(credits).anySatisfy(m -> {
            assertThat(m.getConcept()).isEqualTo("REVERSO GMF 4X1000");
            assertThat(m.getAmount()).isEqualByComparingTo(GMF);
        });
    }

    @Test
    void shouldNotReverseTwice() {
        BigDecimal initial = balance();
        String id = registerTransfer();
        stub.setDefaultBehavior(Behavior.REJECT);
        dispatcher.process(id);

        boolean secondReversal = stateService.applyRejected(id);
        dispatcher.process(id);

        assertThat(secondReversal).isFalse();
        assertThat(balance()).isEqualByComparingTo(initial);
        assertThat(movementsFor(reload(id), "CREDITO")).hasSize(2);
    }

    @Test
    void shouldNeverReverseAnAppliedTransfer() {
        BigDecimal initial = balance();
        String id = registerTransfer();
        dispatcher.process(id);

        boolean reversed = stateService.applyRejected(id);

        Transfer transfer = reload(id);
        assertThat(reversed).isFalse();
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.APLICADA);
        assertThat(transfer.isRequiresReconciliation()).isTrue();
        assertThat(balance()).isEqualByComparingTo(initial.subtract(AMOUNT).subtract(GMF));
        assertThat(movementsFor(transfer, "CREDITO")).isEmpty();
    }

    @Test
    void shouldQueryBeforeResendingAfterTimeoutAndNotSendTwice() {
        String id = registerTransfer();
        stub.enqueue(Behavior.TIMEOUT);
        stub.setTimeoutOutcome(NetworkPaymentStatus.ACEPTADO);

        dispatcher.process(id);
        Transfer pending = reload(id);
        assertThat(pending.getStatus()).isEqualTo(TransferStatus.EN_PROCESO);
        assertThat(pending.getLastNetworkStatus()).isEqualTo("RESULTADO_DESCONOCIDO");

        dispatcher.process(id);

        assertThat(reload(id).getStatus()).isEqualTo(TransferStatus.APLICADA);
        assertThat(stub.sentReferences()).hasSize(1);
    }

    @Test
    void shouldResendWithSameReferenceWhenNetworkReportsNoExisteAfterTimeout() {
        String id = registerTransfer();
        stub.enqueue(Behavior.TIMEOUT);
        stub.setTimeoutOutcome(null);

        dispatcher.process(id);
        dispatcher.process(id);

        Transfer transfer = reload(id);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.APLICADA);
        assertThat(stub.sentReferences())
                .containsExactly(transfer.getNetworkReference(), transfer.getNetworkReference());
    }

    @Test
    void shouldTreatSlowResponseBeyondReadTimeoutAsUnknownOutcome() {
        String id = registerTransfer();
        stub.setSlowDelay(Duration.ofSeconds(5));
        stub.enqueue(Behavior.SLOW);

        dispatcher.process(id);
        assertThat(reload(id).getLastNetworkStatus()).isEqualTo("RESULTADO_DESCONOCIDO");

        dispatcher.process(id);
        assertThat(reload(id).getStatus()).isEqualTo(TransferStatus.APLICADA);
        assertThat(stub.sentReferences()).hasSize(1);
    }

    @Test
    void shouldScheduleRetryOn503AndRetryWithSameReference() {
        String id = registerTransfer();
        stub.enqueue(Behavior.UNAVAILABLE);

        dispatcher.process(id);
        Transfer afterFailure = reload(id);
        assertThat(afterFailure.getStatus()).isEqualTo(TransferStatus.EN_PROCESO);
        assertThat(afterFailure.getLastNetworkStatus()).isEqualTo("RED_NO_DISPONIBLE");
        assertThat(afterFailure.getNextAttemptAt()).isNotNull();

        dispatcher.process(id);

        Transfer transfer = reload(id);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.APLICADA);
        assertThat(stub.sentReferences()).hasSize(2).containsOnly(transfer.getNetworkReference());
    }

    @Test
    void shouldStopRetryingAfterMaxAttemptsAndFlagForReconciliation() {
        String id = registerTransfer();
        stub.setDefaultBehavior(Behavior.UNAVAILABLE);
        stub.setQueryUnavailable(true);

        for (int i = 0; i < 10; i++) {
            dispatcher.process(id);
        }

        Transfer transfer = reload(id);
        assertThat(transfer.getDispatchAttempts()).isEqualTo(4);
        assertThat(transfer.isRequiresReconciliation()).isTrue();
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.EN_PROCESO);
        assertThat(transfer.isReversed()).isFalse();
    }

    @Test
    void shouldKeepPendingReconciliationWhenNetworkReportsEnProceso() {
        String id = registerTransfer();
        stub.setDefaultBehavior(Behavior.IN_PROCESS);

        dispatcher.process(id);
        dispatcher.process(id);

        Transfer transfer = reload(id);
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.EN_PROCESO);
        assertThat(transfer.getLastNetworkStatus()).isEqualTo("EN_PROCESO");
        assertThat(stub.sentReferences()).hasSize(1);
    }

    @Test
    void shouldNotResendUncertainPaymentOutsideIdempotencyWindow() {
        String id = registerTransfer();
        stub.enqueue(Behavior.TIMEOUT);
        stub.setTimeoutOutcome(null);
        dispatcher.process(id);
        Transfer transfer = reload(id);
        transfer.setFirstSentAt(Instant.now().minus(Duration.ofHours(25)));
        transferRepository.save(transfer);

        dispatcher.process(id);

        Transfer result = reload(id);
        assertThat(result.isRequiresReconciliation()).isTrue();
        assertThat(result.getLastNetworkStatus()).isEqualTo("NO_EXISTE_FUERA_VENTANA_IDEMPOTENCIA");
        assertThat(stub.sentReferences()).hasSize(1);
    }

    @Test
    void shouldNotSendTwiceWhenDispatchedConcurrently() throws Exception {
        String id = registerTransfer();
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        stub.setSendListener(instruction -> {
            sending.countDown();
            await(release);
        });
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = executor.submit(() -> dispatcher.process(id));
            assertThat(sending.await(5, TimeUnit.SECONDS)).isTrue();
            Future<?> second = executor.submit(() -> dispatcher.process(id));
            second.get(5, TimeUnit.SECONDS);
            release.countDown();
            first.get(5, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }

        assertThat(stub.sentReferences()).hasSize(1);
        assertThat(reload(id).getStatus()).isEqualTo(TransferStatus.APLICADA);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}

