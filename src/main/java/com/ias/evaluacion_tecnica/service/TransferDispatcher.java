package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.client.InterbankClientErrorException;
import com.ias.evaluacion_tecnica.client.InterbankPaymentClient;
import com.ias.evaluacion_tecnica.client.InterbankUnavailableException;
import com.ias.evaluacion_tecnica.client.InterbankUnknownOutcomeException;
import com.ias.evaluacion_tecnica.client.NetworkPaymentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Envia las transferencias ya debitadas (confirmadas en BD) a la Red Interbancaria.
 * No es transaccional: las llamadas HTTP ocurren fuera de cualquier transaccion.
 */
@Service
public class TransferDispatcher {

    private static final Logger LOG = LoggerFactory.getLogger(TransferDispatcher.class);

    private final TransferDispatchStateService stateService;
    private final InterbankPaymentClient client;

    public TransferDispatcher(TransferDispatchStateService stateService, InterbankPaymentClient client) {
        this.stateService = stateService;
        this.client = client;
    }

    public void processPending() {
        for (String transferId : stateService.findDispatchableIds()) {
            try {
                process(transferId);
            } catch (DataAccessException ex) {
                LOG.error("Error de persistencia procesando transferencia {}", transferId);
            }
        }
    }

    public void process(String transferId) {
        Optional<DispatchTask> claimed = stateService.claim(transferId);
        claimed.ifPresent(this::execute);
    }

    private void execute(DispatchTask task) {
        String transferId = task.transferId();
        try {
            NetworkPaymentStatus status = task.action() == DispatchTask.Action.SEND
                    ? client.send(task.instruction())
                    : reconcile(task);
            if (status != null) {
                handle(transferId, status);
            }
        } catch (InterbankUnavailableException ex) {
            LOG.warn("Red no disponible para transferencia {} (HTTP {})", transferId, ex.getStatusCode());
            stateService.scheduleRetry(transferId, "RED_NO_DISPONIBLE");
        } catch (InterbankUnknownOutcomeException ex) {
            LOG.warn("Resultado desconocido para transferencia {}; se consultara antes de reenviar", transferId);
            stateService.scheduleRetry(transferId, "RESULTADO_DESCONOCIDO");
        } catch (InterbankClientErrorException ex) {
            stateService.markForReconciliation(transferId, "SOLICITUD_RECHAZADA_HTTP_" + ex.getStatusCode());
        }
    }

    private NetworkPaymentStatus reconcile(DispatchTask task) {
        NetworkPaymentStatus status = client.query(task.instruction().reference());
        if (status != NetworkPaymentStatus.NO_EXISTE) {
            return status;
        }
        if (!task.withinIdempotencyWindow()) {
            stateService.markForReconciliation(task.transferId(), "NO_EXISTE_FUERA_VENTANA_IDEMPOTENCIA");
            return null;
        }
        LOG.info("Reenvio controlado de transferencia {} con la misma referencia", task.transferId());
        return client.send(task.instruction());
    }

    private void handle(String transferId, NetworkPaymentStatus status) {
        switch (status) {
            case ACEPTADO -> stateService.applyAccepted(transferId);
            case RECHAZADO -> stateService.applyRejected(transferId);
            case EN_PROCESO, NO_EXISTE -> stateService.scheduleRetry(transferId, status.name());
        }
    }
}
