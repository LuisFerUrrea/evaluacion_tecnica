package com.ias.evaluacion_tecnica.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ias.evaluacion_tecnica.model.Transfer;
import com.ias.evaluacion_tecnica.model.TransferStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransferResponse(
        @JsonProperty("id") String id,
        @JsonProperty("estado") TransferStatus status,
        @JsonProperty("valor") BigDecimal amount,
        @JsonProperty("gmf") BigDecimal gmf,
        @JsonProperty("cuenta_origen") String sourceAccount,
        @JsonProperty("banco_destino") String destinationBank,
        @JsonProperty("cuenta_destino") String destinationAccount,
        @JsonProperty("fecha_creacion") LocalDateTime createdAt
) {
    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(transfer.getId(), transfer.getStatus(), transfer.getAmount(),
                transfer.getGmf(), transfer.getSourceAccount(), transfer.getDestinationBank(),
                transfer.getDestinationAccount(), transfer.getCreatedAt());
    }
}

