package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.dto.MovementPageResponse;
import com.ias.evaluacion_tecnica.exception.ForbiddenAccessException;
import com.ias.evaluacion_tecnica.exception.InvalidRequestException;
import com.ias.evaluacion_tecnica.exception.ResourceNotFoundException;
import com.ias.evaluacion_tecnica.model.Account;
import com.ias.evaluacion_tecnica.model.AccountStatus;
import com.ias.evaluacion_tecnica.model.Movement;
import com.ias.evaluacion_tecnica.repository.AccountRepository;
import com.ias.evaluacion_tecnica.repository.MovementRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MovementServiceTest {

    private static final String CLIENT_ID = "CLI-1001";
    private static final String ACCOUNT = "4010000011";

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private MovementRepository movementRepository;
    private MovementService movementService;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        movementService = new MovementService(accountRepository, movementRepository,
                new QueryConcurrencyLimiter(2, 100));
    }

    private void givenOwnedAccount() {
        Account account = new Account(ACCOUNT, CLIENT_ID, "AHORROS", AccountStatus.ACTIVA,
                new BigDecimal("1500000"), new BigDecimal("600000"), BigDecimal.ZERO, false);
        when(accountRepository.findById(ACCOUNT)).thenReturn(Optional.of(account));
    }

    private static Movement movement(String id, String timestamp) {
        return new Movement(id, ACCOUNT, Instant.parse(timestamp), "DEBITO", "TEST", BigDecimal.ONE, "REF");
    }

    @Test
    void shouldReturnFirstPageWithNextCursorWhenMoreResultsExist() {
        givenOwnedAccount();
        List<Movement> fetched = List.of(
                movement("M-000104", "2026-11-03T15:05:47Z"),
                movement("M-000103", "2026-11-03T00:40:03Z"),
                movement("M-000102", "2026-11-03T00:40:03Z"));
        when(movementRepository.findFirstPage(eq(ACCOUNT), any(), any(), eq(Limit.of(3)))).thenReturn(fetched);

        MovementPageResponse page = movementService.getMovements(CLIENT_ID, ACCOUNT, null, null, null, 2);

        assertThat(page.movements()).extracting("id").containsExactly("M-000104", "M-000103");
        assertThat(page.nextCursor()).isEqualTo(MovementService.encodeCursor(fetched.get(1)));
    }

    @Test
    void shouldUseTimestampAndIdKeysetForNextPageAndReturnNullCursorOnLastPage() {
        givenOwnedAccount();
        Movement last = movement("M-000103", "2026-11-03T00:40:03Z");
        String cursor = MovementService.encodeCursor(last);
        when(movementRepository.findNextPage(eq(ACCOUNT), any(), any(), eq(last.getTimestamp()),
                eq("M-000103"), eq(Limit.of(3))))
                .thenReturn(List.of(movement("M-000102", "2026-11-03T00:40:03Z")));

        MovementPageResponse page = movementService.getMovements(CLIENT_ID, ACCOUNT, null, null, cursor, 2);

        assertThat(page.movements()).extracting("id").containsExactly("M-000102");
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void shouldConvertDateRangeUsingBogotaTimeZone() {
        givenOwnedAccount();
        when(movementRepository.findFirstPage(any(), any(), any(), any())).thenReturn(List.of());

        movementService.getMovements(CLIENT_ID, ACCOUNT, LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 2), null, null);

        verify(movementRepository).findFirstPage(ACCOUNT, Instant.parse("2026-11-02T05:00:00Z"),
                Instant.parse("2026-11-03T05:00:00Z"), Limit.of(MovementService.DEFAULT_LIMIT + 1));
    }

    @Test
    void shouldRejectLimitAboveMaximum() {
        givenOwnedAccount();

        assertThatThrownBy(() -> movementService.getMovements(CLIENT_ID, ACCOUNT, null, null, null, 500))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void shouldRejectInvalidCursor() {
        givenOwnedAccount();

        assertThatThrownBy(() -> movementService.getMovements(CLIENT_ID, ACCOUNT, null, null, "@@invalid", 10))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void shouldRejectInvertedDateRange() {
        givenOwnedAccount();

        assertThatThrownBy(() -> movementService.getMovements(CLIENT_ID, ACCOUNT,
                LocalDate.of(2026, 11, 5), LocalDate.of(2026, 11, 1), null, 10))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void shouldRejectMovementsQueryFromNonOwner() {
        givenOwnedAccount();

        assertThatThrownBy(() -> movementService.getMovements("CLI-1002", ACCOUNT, null, null, null, 10))
                .isInstanceOf(ForbiddenAccessException.class);
    }

    @Test
    void shouldReturnNotFoundWhenAccountDoesNotExist() {
        when(accountRepository.findById("999")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> movementService.getMovements(CLIENT_ID, "999", null, null, null, 10))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
