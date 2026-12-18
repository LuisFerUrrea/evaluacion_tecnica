package com.ias.evaluacion_tecnica.client;

public class InterbankUnknownOutcomeException extends InterbankException {

    public InterbankUnknownOutcomeException(String message) {
        super(message);
    }

    public InterbankUnknownOutcomeException(String message, Throwable cause) {
        super(message, cause);
    }
}
