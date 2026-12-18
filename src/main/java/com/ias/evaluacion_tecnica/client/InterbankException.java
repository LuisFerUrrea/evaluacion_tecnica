package com.ias.evaluacion_tecnica.client;

public abstract class InterbankException extends RuntimeException {

    protected InterbankException(String message) {
        super(message);
    }

    protected InterbankException(String message, Throwable cause) {
        super(message, cause);
    }
}
