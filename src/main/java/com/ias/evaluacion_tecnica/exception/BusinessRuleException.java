package com.ias.evaluacion_tecnica.exception;

import lombok.Getter;

@Getter
public class BusinessRuleException extends RuntimeException {

    private final BusinessErrorCode code;

    public BusinessRuleException(BusinessErrorCode code, String message) {
        super(message);
        this.code = code;
    }
}

