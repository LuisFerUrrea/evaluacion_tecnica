package com.ias.evaluacion_tecnica.client;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

record InterbankPaymentRequest(
        @JsonProperty("referencia") String reference,
        @JsonProperty("banco_destino") String destinationBank,
        @JsonProperty("cuenta_destino") String destinationAccount,
        @JsonProperty("tipo_documento") String documentType,
        @JsonProperty("numero_documento") String documentNumber,
        @JsonProperty("valor") BigDecimal amount
) {
    static InterbankPaymentRequest from(PaymentInstruction instruction) {
        return new InterbankPaymentRequest(instruction.reference(), instruction.destinationBank(),
                instruction.destinationAccount(), instruction.documentType(), instruction.documentNumber(),
                instruction.amount());
    }

    @Override
    public String toString() {
        return "InterbankPaymentRequest[reference=" + reference + "]";
    }
}
