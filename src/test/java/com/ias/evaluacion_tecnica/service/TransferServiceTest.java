package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.dto.TransferRequest;
import com.ias.evaluacion_tecnica.dto.TransferResponse;
import com.ias.evaluacion_tecnica.exception.BusinessErrorCode;
import com.ias.evaluacion_tecnica.exception.BusinessRuleException;
import com.ias.evaluacion_tecnica.exception.ForbiddenAccessException;
import com.ias.evaluacion_tecnica.exception.IdempotencyConflictException;
import com.ias.evaluacion_tecnica.exception.ResourceNotFoundException;
import com.ias.evaluacion_tecnica.model.Account;
import com.ias.evaluacion_tecnica.model.AccountStatus;
import com.ias.evaluacion_tecnica.model.Movement;
import com.ias.evaluacion_tecnica.model.Transfer;
import com.ias.evaluacion_tecnica.model.TransferStatus;
import com.ias.evaluacion_tecnica.repository.AccountRepository;
import com.ias.evaluacion_tecnica.repository.MovementRepository;
import com.ias.evaluacion_tecnica.repository.TransferRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    private static final String CLIENT_ID = "CLI-1001";
    private static final String KEY = "6f1c2a52-0e5b-4a8e-9a39-2b1f2f5b8c11";

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private MovementRepository movementRepository;
    @Mock
    private TransferRepository transferRepository;
    @InjectMocks
    private TransferService transferService;

    private static Account account(String number, String clientId, AccountStatus status, String accounting,
                                   String clearing, String held, boolean exempt) {
        return new Account(number, clientId, "AHORROS", status, new BigDecimal(accounting),
                new BigDecimal(clearing), new BigDecimal(held), exempt);
    }

    private static Account defaultAccount() {
        return account("4010000011", CLIENT_ID, AccountStatus.ACTIVA, "1500000.00", "600000.00", "0.00", false);
    }

    private static TransferRequest request(String sourceAccount, String amount) {
        return new TransferRequest(sourceAccount, "0071", "31877250", "CC", "1036654321",
                "Juan Perez", new BigDecimal(amount));
    }

    private void givenAccount(Account account, String clientId) {
        when(accountRepository.findByIdForUpdate(account.getAccountNumber())).thenReturn(Optional.of(account));
        when(transferRepository.findByClientIdAndIdempotencyKey(clientId, KEY)).thenReturn(Optional.empty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void shouldRegisterTransferAndDebitAmountAndGmfInSeparateMovements() {
        Account account = defaultAccount();
        givenAccount(account, CLIENT_ID);

        TransferService.TransferResult result =
                transferService.createTransfer(CLIENT_ID, KEY, request("4010000011", "150000"));

        assertThat(result.replayed()).isFalse();
        assertThat(result.response().status()).isEqualTo(TransferStatus.REGISTRADA);
        assertThat(result.response().amount()).isEqualByComparingTo("150000");
        assertThat(account.getAccountingBalance()).isEqualByComparingTo("1349400");
        ArgumentCaptor<List<Movement>> captor = ArgumentCaptor.forClass(List.class);
        verify(movementRepository).saveAll(captor.capture());
        List<Movement> movements = captor.getValue();
        assertThat(movements).hasSize(2);
        assertThat(movements.get(0).getAmount()).isEqualByComparingTo("150000");
        assertThat(movements.get(1).getAmount()).isEqualByComparingTo("600");
        assertThat(movements.get(0).getReference()).isEqualTo(movements.get(1).getReference());
        verify(transferRepository).saveAndFlush(any(Transfer.class));
    }

    @Test
    void shouldChargeFourPerThousandGmfOnNonExemptAccount() {
        givenAccount(defaultAccount(), CLIENT_ID);

        TransferResponse response = transferService.createTransfer(CLIENT_ID, KEY, request("4010000011", "150000")).response();

        assertThat(response.gmf()).isEqualByComparingTo("600");
    }

    @Test
    void shouldNotChargeGmfWhenAccountIsExempt() {
        Account exempt = account("4010000037", "CLI-1002", AccountStatus.ACTIVA, "5000000.00", "0.00", "0.00", true);
        givenAccount(exempt, "CLI-1002");

        TransferResponse response = transferService.createTransfer("CLI-1002", KEY, request("4010000037", "150000")).response();

        assertThat(response.gmf()).isEqualByComparingTo("0");
        assertThat(exempt.getAccountingBalance()).isEqualByComparingTo("4850000");
    }

    @Test
    void shouldRejectWhenAvailableBalanceDoesNotCoverAmountPlusGmf() {
        Account account = defaultAccount();
        givenAccount(account, CLIENT_ID);

        assertThatThrownBy(() -> transferService.createTransfer(CLIENT_ID, KEY, request("4010000011", "900000")))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo(BusinessErrorCode.FONDOS_INSUFICIENTES);
        verify(movementRepository, never()).saveAll(any());
        assertThat(account.getAccountingBalance()).isEqualByComparingTo("1500000");
    }

    @Test
    void shouldAllowTransferWhenAmountPlusGmfEqualsAvailableBalance() {
        Account account = account("4010000029", CLIENT_ID, AccountStatus.ACTIVA, "2008000.00", "0.00", "0.00", false);
        givenAccount(account, CLIENT_ID);

        TransferResponse response = transferService.createTransfer(CLIENT_ID, KEY, request("4010000029", "2000000")).response();

        assertThat(response.gmf()).isEqualByComparingTo("8000");
        assertThat(account.getAccountingBalance()).isEqualByComparingTo("0");
    }

    @Test
    void shouldConsiderHeldAmountWhenValidatingFunds() {
        Account account = account("4010000045", "CLI-1003", AccountStatus.ACTIVA, "3200000.00", "0.00", "1200000.00", false);
        givenAccount(account, "CLI-1003");

        assertThatThrownBy(() -> transferService.createTransfer("CLI-1003", KEY, request("4010000045", "2000000")))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo(BusinessErrorCode.FONDOS_INSUFICIENTES);
    }

    @Test
    void shouldRejectWhenAccountIsBlocked() {
        Account blocked = account("4010000052", "CLI-1004", AccountStatus.BLOQUEADA, "900000.00", "0.00", "0.00", false);
        givenAccount(blocked, "CLI-1004");

        assertThatThrownBy(() -> transferService.createTransfer("CLI-1004", KEY, request("4010000052", "150000")))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo(BusinessErrorCode.CUENTA_BLOQUEADA);
    }

    @Test
    void shouldRejectAmountBelowMinimum() {
        givenAccount(defaultAccount(), CLIENT_ID);

        assertThatThrownBy(() -> transferService.createTransfer(CLIENT_ID, KEY, request("4010000011", "999")))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo(BusinessErrorCode.VALOR_FUERA_DE_RANGO);
    }

    @Test
    void shouldRejectAmountAboveMaximum() {
        givenAccount(defaultAccount(), CLIENT_ID);

        assertThatThrownBy(() -> transferService.createTransfer(CLIENT_ID, KEY, request("4010000011", "20000001")))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code").isEqualTo(BusinessErrorCode.VALOR_FUERA_DE_RANGO);
    }

    @Test
    void shouldRejectWhenClientIsNotAccountOwner() {
        givenAccount(defaultAccount(), "CLI-1002");

        assertThatThrownBy(() -> transferService.createTransfer("CLI-1002", KEY, request("4010000011", "150000")))
                .isInstanceOf(ForbiddenAccessException.class);
        verify(movementRepository, never()).saveAll(any());
    }

    @Test
    void shouldReturnOriginalResultWhenSameRequestIsRepeated() {
        Account account = defaultAccount();
        TransferRequest request = request("4010000011", "150000");
        when(accountRepository.findByIdForUpdate("4010000011")).thenReturn(Optional.of(account));
        when(transferRepository.findByClientIdAndIdempotencyKey(CLIENT_ID, KEY))
                .thenReturn(Optional.of(existingTransfer(transferService.fingerprint(request))));

        TransferService.TransferResult result = transferService.createTransfer(CLIENT_ID, KEY, request);

        assertThat(result.replayed()).isTrue();
        assertThat(result.response().id()).isEqualTo("T1");
        verify(movementRepository, never()).saveAll(any());
        assertThat(account.getAccountingBalance()).isEqualByComparingTo("1500000");
    }

    @Test
    void shouldReturnConflictWhenSameKeyIsUsedWithDifferentBody() {
        when(accountRepository.findByIdForUpdate("4010000011")).thenReturn(Optional.of(defaultAccount()));
        when(transferRepository.findByClientIdAndIdempotencyKey(CLIENT_ID, KEY))
                .thenReturn(Optional.of(existingTransfer(transferService.fingerprint(request("4010000011", "150000")))));

        assertThatThrownBy(() -> transferService.createTransfer(CLIENT_ID, KEY, request("4010000011", "200000")))
                .isInstanceOf(IdempotencyConflictException.class);
        verify(movementRepository, never()).saveAll(any());
    }

    @Test
    void shouldProduceSameFingerprintForEquivalentAmounts() {
        assertThat(transferService.fingerprint(request("4010000011", "150000")))
                .isEqualTo(transferService.fingerprint(request("4010000011", "150000.00")));
    }

    @Test
    void shouldReturnTransferWhenClientIsOwner() {
        when(transferRepository.findById("T1")).thenReturn(Optional.of(existingTransfer("fp")));

        TransferResponse response = transferService.getTransfer(CLIENT_ID, "T1");

        assertThat(response.id()).isEqualTo("T1");
        assertThat(response.status()).isEqualTo(TransferStatus.REGISTRADA);
    }

    @Test
    void shouldRejectTransferQueryFromAnotherClient() {
        when(transferRepository.findById("T1")).thenReturn(Optional.of(existingTransfer("fp")));

        assertThatThrownBy(() -> transferService.getTransfer("CLI-1002", "T1"))
                .isInstanceOf(ForbiddenAccessException.class);
    }

    @Test
    void shouldReturnNotFoundWhenTransferDoesNotExist() {
        when(transferRepository.findById("X")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transferService.getTransfer(CLIENT_ID, "X"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private Transfer existingTransfer(String fingerprint) {
        Transfer transfer = new Transfer();
        transfer.setId("T1");
        transfer.setClientId(CLIENT_ID);
        transfer.setSourceAccount("4010000011");
        transfer.setAmount(new BigDecimal("150000"));
        transfer.setGmf(new BigDecimal("600"));
        transfer.setStatus(TransferStatus.REGISTRADA);
        transfer.setIdempotencyKey(KEY);
        transfer.setRequestFingerprint(fingerprint);
        return transfer;
    }
}

