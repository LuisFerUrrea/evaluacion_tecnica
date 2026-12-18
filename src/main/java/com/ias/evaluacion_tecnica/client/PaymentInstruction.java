package com.ias.evaluacion_tecnica.client;

import com.ias.evaluacion_tecnica.service.SensitiveDataMasker;

import java.math.BigDecimal;

public record PaymentInstruction(
        String reference,
        String destinationBank,
        String destinationAccount,
        String documentType,
        String documentNumber,
        BigDecimal amount
) {
    @Override
    public String toString() {
        return "PaymentInstruction[reference=" + reference
                + ", destinationBank=" + destinationBank
                + ", destinationAccount=" + SensitiveDataMasker.mask(destinationAccount)
                + ", documentType=" + documentType
                + ", documentNumber=" + SensitiveDataMasker.mask(documentNumber)
                + ", amount=***]";
    }
}
