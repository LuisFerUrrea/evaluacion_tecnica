package com.ias.evaluacion_tecnica.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record TransferRequest(
        @JsonProperty("cuenta_origen") @NotBlank @Size(max = 20) String sourceAccount,
        @JsonProperty("banco_destino") @NotBlank @Size(max = 10) String destinationBank,
        @JsonProperty("cuenta_destino") @NotBlank @Size(max = 30) String destinationAccount,
        @JsonProperty("tipo_documento_beneficiario") @NotBlank @Size(max = 5) String beneficiaryDocumentType,
        @JsonProperty("numero_documento_beneficiario") @NotBlank @Size(max = 20) String beneficiaryDocumentNumber,
        @JsonProperty("nombre_beneficiario") @NotBlank @Size(max = 100) String beneficiaryName,
        @JsonProperty("valor") @NotNull @Positive BigDecimal amount
) {
}

