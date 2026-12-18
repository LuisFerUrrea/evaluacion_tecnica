package com.ias.evaluacion_tecnica.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ias.evaluacion_tecnica.model.Movement;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public record MovementResponse(
        @JsonProperty("id") String id,
        @JsonProperty("fecha_hora") OffsetDateTime timestamp,
        @JsonProperty("tipo") String type,
        @JsonProperty("concepto") String concept,
        @JsonProperty("valor") BigDecimal amount,
        @JsonProperty("referencia") String reference
) {
    private static final ZoneId BANK_ZONE = ZoneId.of("America/Bogota");

    public static MovementResponse from(Movement movement) {
        return new MovementResponse(movement.getId(), movement.getTimestamp().atZone(BANK_ZONE).toOffsetDateTime(),
                movement.getType(), movement.getConcept(), movement.getAmount(), movement.getReference());
    }
}

