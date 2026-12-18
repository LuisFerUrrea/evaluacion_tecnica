package com.ias.evaluacion_tecnica.client;

public class InterbankUnavailableException extends InterbankException {

    private final int statusCode;

    public InterbankUnavailableException(int statusCode) {
        super("Red Interbancaria no disponible (HTTP " + statusCode + ")");
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
