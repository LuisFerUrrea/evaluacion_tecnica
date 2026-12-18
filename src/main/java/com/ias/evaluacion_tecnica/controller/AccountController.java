package com.ias.evaluacion_tecnica.controller;

import com.ias.evaluacion_tecnica.dto.MovementPageResponse;
import com.ias.evaluacion_tecnica.service.MovementService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/v1/cuentas")
public class AccountController {

    private final MovementService movementService;

    public AccountController(MovementService movementService) {
        this.movementService = movementService;
    }

    @GetMapping("/{numero}/movimientos")
    public MovementPageResponse getMovements(
            @RequestHeader(TransferController.CLIENT_HEADER) String clientId,
            @PathVariable("numero") String accountNumber,
            @RequestParam(name = "desde", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "hasta", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "limite", required = false) Integer limit) {
        return movementService.getMovements(clientId, accountNumber, from, to, cursor, limit);
    }
}

