package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.client.PaymentInstruction;

public record DispatchTask(
        String transferId,
        Action action,
        PaymentInstruction instruction,
        boolean withinIdempotencyWindow
) {
    public enum Action {
        SEND,
        QUERY
    }
}
