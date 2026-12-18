package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.dto.MovementPageResponse;
import com.ias.evaluacion_tecnica.dto.MovementResponse;
import com.ias.evaluacion_tecnica.exception.ForbiddenAccessException;
import com.ias.evaluacion_tecnica.exception.InvalidRequestException;
import com.ias.evaluacion_tecnica.exception.ResourceNotFoundException;
import com.ias.evaluacion_tecnica.model.Account;
import com.ias.evaluacion_tecnica.model.Movement;
import com.ias.evaluacion_tecnica.repository.AccountRepository;
import com.ias.evaluacion_tecnica.repository.MovementRepository;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;

@Service
public class MovementService {

    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 100;
    private static final ZoneId BANK_ZONE = ZoneId.of("America/Bogota");
    private static final Instant MIN_INSTANT = Instant.parse("1900-01-01T00:00:00Z");
    private static final Instant MAX_INSTANT = Instant.parse("9999-12-31T00:00:00Z");

    private final AccountRepository accountRepository;
    private final MovementRepository movementRepository;
    private final QueryConcurrencyLimiter queryLimiter;

    public MovementService(AccountRepository accountRepository, MovementRepository movementRepository,
                           QueryConcurrencyLimiter queryLimiter) {
        this.accountRepository = accountRepository;
        this.movementRepository = movementRepository;
        this.queryLimiter = queryLimiter;
    }

    @Transactional(readOnly = true)
    public MovementPageResponse getMovements(String clientId, String accountNumber, LocalDate from,
                                             LocalDate to, String cursor, Integer limit) {
        validateOwnership(clientId, accountNumber);
        Instant fromInstant = from == null ? MIN_INSTANT : from.atStartOfDay(BANK_ZONE).toInstant();
        Instant toInstant = to == null ? MAX_INSTANT : to.plusDays(1).atStartOfDay(BANK_ZONE).toInstant();
        if (!fromInstant.isBefore(toInstant)) {
            throw new InvalidRequestException("'desde' no puede ser posterior a 'hasta'");
        }
        int pageSize = resolveLimit(limit);
        Limit fetchLimit = Limit.of(pageSize + 1);

        List<Movement> movements = queryLimiter.execute(() -> cursor == null || cursor.isBlank()
                ? movementRepository.findFirstPage(accountNumber, fromInstant, toInstant, fetchLimit)
                : findNextPage(accountNumber, fromInstant, toInstant, cursor, fetchLimit));

        boolean hasMore = movements.size() > pageSize;
        List<Movement> page = hasMore ? movements.subList(0, pageSize) : movements;
        String nextCursor = hasMore ? encodeCursor(page.getLast()) : null;
        return new MovementPageResponse(page.stream().map(MovementResponse::from).toList(), nextCursor);
    }

    private void validateOwnership(String clientId, String accountNumber) {
        Account account = accountRepository.findById(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("La cuenta no existe"));
        if (!account.getClientId().equals(clientId)) {
            throw new ForbiddenAccessException("La cuenta no pertenece al cliente");
        }
    }

    private List<Movement> findNextPage(String accountNumber, Instant from, Instant to, String cursor, Limit limit) {
        String[] parts = decodeCursor(cursor);
        try {
            return movementRepository.findNextPage(accountNumber, from, to, Instant.parse(parts[0]), parts[1], limit);
        } catch (DateTimeParseException ex) {
            throw new InvalidRequestException("Cursor invalido");
        }
    }

    private int resolveLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidRequestException("'limite' debe estar entre 1 y " + MAX_LIMIT);
        }
        return limit;
    }

    static String encodeCursor(Movement movement) {
        String raw = movement.getTimestamp() + "|" + movement.getId();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private String[] decodeCursor(String cursor) {
        String raw;
        try {
            raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw new InvalidRequestException("Cursor invalido");
        }
        String[] parts = raw.split("\\|", 2);
        if (parts.length != 2 || parts[1].isBlank()) {
            throw new InvalidRequestException("Cursor invalido");
        }
        return parts;
    }
}
