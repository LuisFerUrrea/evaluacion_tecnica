package com.ias.evaluacion_tecnica.performance;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba de carga ligera de GET /v1/cuentas/{numero}/movimientos.
 * Usa una base H2 aislada y una cuenta sintetica; no modifica data.sql.
 * Se ejecuta solo con: gradlew.bat performanceTest
 */
@Tag("performance")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:perfdb;DB_CLOSE_DELAY=-1",
        "interbank.dispatcher.enabled=false",
        "movements.query.max-concurrent=8",
        "movements.query.acquire-timeout-ms=2000"
})
class MovementsLoadTest {

    private static final String ACCOUNT = "9990000001";
    private static final String CLIENT = "PERF-0001";
    private static final int MOVEMENTS = Integer.getInteger("perf.movements", 90_000);
    private static final int CONCURRENCY = Integer.getInteger("perf.concurrency", 8);
    private static final int REQUESTS = Integer.getInteger("perf.requests", 2_000);
    private static final int WARMUP = 200;
    private static final int PAGE_SIZE = 100;
    private static final long P95_TARGET_MS = 300;
    private static final Pattern CURSOR = Pattern.compile("\"siguiente_cursor\"\\s*:\\s*\"([^\"]+)\"");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private Environment environment;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Test
    void movementsEndpointShouldMeetP95Target() throws Exception {
        seedSyntheticAccount();
        List<String> plan = jdbc.queryForList("EXPLAIN SELECT * FROM movements WHERE account_number = '" + ACCOUNT
                + "' AND timestamp >= TIMESTAMP WITH TIME ZONE '1900-01-01 00:00:00Z'"
                + " AND timestamp < TIMESTAMP WITH TIME ZONE '9999-01-01 00:00:00Z'"
                + " ORDER BY timestamp DESC, id DESC FETCH FIRST 101 ROWS ONLY", String.class);
        System.out.println("PERF_PLAN " + String.join(" ", plan).replaceAll("\\s+", " "));
        String baseUrl = "http://localhost:" + environment.getProperty("local.server.port")
                + "/v1/cuentas/" + ACCOUNT + "/movimientos?limite=" + PAGE_SIZE;
        List<String> cursors = collectCursors(baseUrl, 50);

        runRequests(baseUrl, cursors, WARMUP, new ArrayList<>(), new AtomicInteger());

        List<Long> latencies = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger errors = new AtomicInteger();
        long start = System.nanoTime();
        runRequests(baseUrl, cursors, REQUESTS, latencies, errors);
        double elapsedSec = (System.nanoTime() - start) / 1e9;

        List<Long> sorted = new ArrayList<>(latencies);
        Collections.sort(sorted);
        String report = String.format(
                "movimientos=%d solicitudes=%d concurrencia=%d limite=%d duracion_s=%.2f rps=%.1f "
                        + "p50_ms=%.1f p95_ms=%.1f p99_ms=%.1f max_ms=%.1f errores=%d%n",
                MOVEMENTS, REQUESTS, CONCURRENCY, PAGE_SIZE, elapsedSec, REQUESTS / elapsedSec,
                pct(sorted, 50), pct(sorted, 95), pct(sorted, 99), sorted.getLast() / 1e6, errors.get());
        System.out.print("PERF_RESULT " + report);
        Files.createDirectories(Path.of("build"));
        Files.writeString(Path.of("build", "perf-results.txt"), report);

        assertThat(errors.get()).isZero();
        assertThat(pct(sorted, 95)).isLessThanOrEqualTo(P95_TARGET_MS);
    }

    private void seedSyntheticAccount() {
        jdbc.update("INSERT INTO accounts (account_number, client_id, type, status, accounting_balance, "
                + "clearing_balance, held_amount, gmf_exempt) VALUES (?, ?, 'CORRIENTE', 'ACTIVA', 0, 0, 0, FALSE)",
                ACCOUNT, CLIENT);
        Instant dayStart = Instant.parse("2026-11-12T05:00:00Z");
        long stepMs = Duration.ofDays(1).toMillis() / MOVEMENTS;
        List<Object[]> batch = new ArrayList<>(5_000);
        for (int i = 0; i < MOVEMENTS; i++) {
            // Varios movimientos comparten segundo para ejercitar el desempate por id
            Instant ts = dayStart.plusMillis((i * stepMs) / 1000 * 1000);
            batch.add(new Object[]{String.format("P-%08d", i), ACCOUNT, Timestamp.from(ts), "CREDITO",
                    "RECAUDO SERVICIO", 1000 + (i % 500), "REC-" + i});
            if (batch.size() == 5_000) {
                insert(batch);
            }
        }
        insert(batch);
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM movements WHERE account_number = ?",
                Integer.class, ACCOUNT);
        assertThat(count).isEqualTo(MOVEMENTS);
    }

    private void insert(List<Object[]> batch) {
        if (!batch.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO movements (id, account_number, timestamp, type, concept, amount, reference) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)", batch);
            batch.clear();
        }
    }

    /** Recorre paginas sucesivas para obtener cursores reales (incluye paginas profundas). */
    private List<String> collectCursors(String baseUrl, int pages) throws Exception {
        List<String> cursors = new ArrayList<>();
        cursors.add(null);
        String cursor = null;
        for (int i = 0; i < pages; i++) {
            String url = cursor == null ? baseUrl : baseUrl + "&cursor=" + cursor;
            HttpResponse<String> response = http.send(request(url), HttpResponse.BodyHandlers.ofString());
            Matcher matcher = CURSOR.matcher(response.body());
            if (!matcher.find()) {
                break;
            }
            cursor = matcher.group(1);
            cursors.add(cursor);
        }
        return cursors;
    }

    private void runRequests(String baseUrl, List<String> cursors, int total, List<Long> latencies,
                             AtomicInteger errors) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(CONCURRENCY);
        AtomicInteger counter = new AtomicInteger();
        List<Future<?>> workers = new ArrayList<>();
        for (int w = 0; w < CONCURRENCY; w++) {
            workers.add(pool.submit(() -> {
                int n;
                while ((n = counter.getAndIncrement()) < total) {
                    String cursor = cursors.get(n % cursors.size());
                    String url = cursor == null ? baseUrl : baseUrl + "&cursor=" + cursor;
                    long t0 = System.nanoTime();
                    try {
                        HttpResponse<String> response = http.send(request(url), HttpResponse.BodyHandlers.ofString());
                        latencies.add(System.nanoTime() - t0);
                        if (response.statusCode() != 200) {
                            errors.incrementAndGet();
                        }
                    } catch (IOException ex) {
                        errors.incrementAndGet();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }));
        }
        for (Future<?> worker : workers) {
            worker.get();
        }
        pool.shutdown();
    }

    private HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).header("X-Cliente-Id", CLIENT)
                .timeout(Duration.ofSeconds(10)).GET().build();
    }

    private static double pct(List<Long> sortedNanos, int percentile) {
        int index = (int) Math.ceil(percentile / 100.0 * sortedNanos.size()) - 1;
        return sortedNanos.get(Math.max(index, 0)) / 1e6;
    }
}
