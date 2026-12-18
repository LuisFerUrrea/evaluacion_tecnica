package com.ias.evaluacion_tecnica.exception;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "Recurso no encontrado", ex.getMessage());
    }

    @ExceptionHandler(ForbiddenAccessException.class)
    public ProblemDetail handleForbidden(ForbiddenAccessException ex) {
        return problem(HttpStatus.FORBIDDEN, "Acceso no autorizado", ex.getMessage());
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ProblemDetail handleIdempotencyConflict(IdempotencyConflictException ex) {
        return problem(HttpStatus.CONFLICT, "Conflicto de idempotencia", ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex) {
        return problem(HttpStatus.CONFLICT, "Conflicto de idempotencia",
                "La solicitud ya fue procesada o se esta procesando");
    }

    @ExceptionHandler({InvalidRequestException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail handleInvalidRequest(RuntimeException ex) {
        return problem(HttpStatus.BAD_REQUEST, "Solicitud invalida", ex.getMessage());
    }

    @ExceptionHandler(BusinessRuleException.class)
    public ProblemDetail handleBusinessRule(BusinessRuleException ex) {
        ProblemDetail detail = problem(HttpStatus.UNPROCESSABLE_CONTENT, "Regla de negocio incumplida", ex.getMessage());
        detail.setProperty("codigo", ex.getCode().name());
        return detail;
    }

    @ExceptionHandler(QueryCapacityExceededException.class)
    public ProblemDetail handleQueryCapacity(QueryCapacityExceededException ex) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Servicio temporalmente saturado", ex.getMessage());
    }

    @ExceptionHandler(QueryTimeoutException.class)
    public ProblemDetail handleQueryTimeout(QueryTimeoutException ex) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Consulta cancelada por tiempo",
                "La consulta excedio el tiempo maximo; reduzca el rango o el limite");
    }

    private ProblemDetail problem(HttpStatus status, String title, String message) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
        detail.setTitle(title);
        return detail;
    }
}
