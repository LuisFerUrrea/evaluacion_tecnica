package com.ias.evaluacion_tecnica.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record MovementPageResponse(
        @JsonProperty("movimientos") List<MovementResponse> movements,
        @JsonProperty("siguiente_cursor") String nextCursor
) {
}

