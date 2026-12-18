package com.ias.evaluacion_tecnica.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
record InterbankPaymentResponse(
        @JsonProperty("referencia") String reference,
        @JsonProperty("estado") String status
) {
}
