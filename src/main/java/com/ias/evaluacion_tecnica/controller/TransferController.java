package com.ias.evaluacion_tecnica.controller;

import com.ias.evaluacion_tecnica.dto.TransferRequest;
import com.ias.evaluacion_tecnica.dto.TransferResponse;
import com.ias.evaluacion_tecnica.exception.InvalidRequestException;
import com.ias.evaluacion_tecnica.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/v1/transferencias")
public class TransferController {

    static final String CLIENT_HEADER = "X-Cliente-Id";
    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    public ResponseEntity<TransferResponse> create(@RequestHeader(CLIENT_HEADER) String clientId,
                                                   @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
                                                   @Valid @RequestBody TransferRequest request) {
        String normalizedKey = normalizeKey(idempotencyKey);
        TransferService.TransferResult result = transferService.createTransfer(clientId, normalizedKey, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(result.response());
    }

    @GetMapping("/{id}")
    public TransferResponse get(@RequestHeader(CLIENT_HEADER) String clientId, @PathVariable String id) {
        return transferService.getTransfer(clientId, id);
    }

    private String normalizeKey(String idempotencyKey) {
        try {
            return UUID.fromString(idempotencyKey).toString();
        } catch (IllegalArgumentException ex) {
            throw new InvalidRequestException("Idempotency-Key debe ser un UUID valido");
        }
    }
}

