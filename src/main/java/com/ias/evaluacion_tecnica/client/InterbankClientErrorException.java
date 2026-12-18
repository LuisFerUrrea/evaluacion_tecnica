package com.ias.evaluacion_tecnica.client;

public class InterbankClientErrorException extends InterbankException {

    private final int statusCode;

    public InterbankClientErrorException(int statusCode) {
        super("La Red Interbancaria rechazo la solicitud (HTTP " + statusCode + ")");
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
