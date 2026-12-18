package com.ias.evaluacion_tecnica.exception;

public class QueryCapacityExceededException extends RuntimeException {
    public QueryCapacityExceededException() {
        super("Capacidad de consulta agotada temporalmente; reintente en unos segundos");
    }
}
