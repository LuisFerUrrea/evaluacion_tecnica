package com.ias.evaluacion_tecnica.client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Prueba de contrato: ejecuta el cliente HTTP real contra un servidor HTTP local
 * que valida y simula el contrato de la Red Interbancaria.
 */
class HttpInterbankPaymentClientContractTest {

    private static final String API_KEY = "test-api-key";

    private HttpServer server;
    private HttpInterbankPaymentClient client;
    private final AtomicReference<RecordedRequest> recorded = new AtomicReference<>();
    private volatile Responder responder;

    private record RecordedRequest(String method, String path, String apiKey, String contentType,
                                   String accept, String body) {
    }

    @FunctionalInterface
    private interface Responder {
        void respond(HttpExchange exchange) throws IOException;
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            recorded.set(new RecordedRequest(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("X-Api-Key"),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    exchange.getRequestHeaders().getFirst("Accept"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            responder.respond(exchange);
        });
        server.start();
        client = HttpInterbankPaymentClient.create("http://127.0.0.1:" + server.getAddress().getPort(),
                API_KEY, Duration.ofSeconds(1), Duration.ofMillis(300), null);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private static Responder json(int status, String body) {
        return exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        };
    }

    private static PaymentInstruction instruction() {
        return new PaymentInstruction("T0123456789ABCDEF01", "0071", "31877250", "CC", "1036654321",
                new java.math.BigDecimal("150000"));
    }

    @Test
    void postPagosShouldSendContractFieldsHeadersAndInterpretAccepted() {
        responder = json(200, "{\"referencia\":\"T0123456789ABCDEF01\",\"estado\":\"ACEPTADO\"}");

        NetworkPaymentStatus status = client.send(instruction());

        RecordedRequest request = recorded.get();
        assertThat(status).isEqualTo(NetworkPaymentStatus.ACEPTADO);
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/pagos");
        assertThat(request.apiKey()).isEqualTo(API_KEY);
        assertThat(request.contentType()).startsWith("application/json");
        assertThat(request.accept()).contains("application/json");
        assertThat(request.body())
                .contains("\"referencia\":\"T0123456789ABCDEF01\"")
                .contains("\"banco_destino\":\"0071\"")
                .contains("\"cuenta_destino\":\"31877250\"")
                .contains("\"tipo_documento\":\"CC\"")
                .contains("\"numero_documento\":\"1036654321\"")
                .contains("\"valor\":150000");
    }

    @Test
    void postPagosShouldInterpretRejectedAndInProcess() {
        responder = json(200, "{\"estado\":\"RECHAZADO\"}");
        assertThat(client.send(instruction())).isEqualTo(NetworkPaymentStatus.RECHAZADO);

        responder = json(202, "{\"estado\":\"EN_PROCESO\"}");
        assertThat(client.send(instruction())).isEqualTo(NetworkPaymentStatus.EN_PROCESO);
    }

    @Test
    void getPagosShouldUseReferenceInPathAndInterpretStatus() {
        responder = json(200, "{\"referencia\":\"T0123456789ABCDEF01\",\"estado\":\"ACEPTADO\"}");

        NetworkPaymentStatus status = client.query("T0123456789ABCDEF01");

        RecordedRequest request = recorded.get();
        assertThat(status).isEqualTo(NetworkPaymentStatus.ACEPTADO);
        assertThat(request.method()).isEqualTo("GET");
        assertThat(request.path()).isEqualTo("/pagos/T0123456789ABCDEF01");
        assertThat(request.apiKey()).isEqualTo(API_KEY);
        assertThat(request.body()).isEmpty();
    }

    @Test
    void getPagosShouldInterpretNoExisteInBodyOrAs404() {
        responder = json(200, "{\"estado\":\"NO_EXISTE\"}");
        assertThat(client.query("REF1")).isEqualTo(NetworkPaymentStatus.NO_EXISTE);

        responder = json(404, "{\"estado\":\"NO_EXISTE\"}");
        assertThat(client.query("REF1")).isEqualTo(NetworkPaymentStatus.NO_EXISTE);
    }

    @Test
    void shouldMap503ToUnavailable() {
        responder = json(503, "{\"error\":\"mantenimiento\"}");

        assertThatThrownBy(() -> client.send(instruction()))
                .isInstanceOf(InterbankUnavailableException.class)
                .extracting("statusCode").isEqualTo(503);
    }

    @Test
    void shouldMapTimeoutToUnknownOutcome() {
        responder = exchange -> {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            json(200, "{\"estado\":\"ACEPTADO\"}").respond(exchange);
        };

        assertThatThrownBy(() -> client.send(instruction()))
                .isInstanceOf(InterbankUnknownOutcomeException.class);
    }

    @Test
    void shouldMapUnknownStatusOrInvalidBodyToUnknownOutcome() {
        responder = json(200, "{\"estado\":\"OTRO\"}");
        assertThatThrownBy(() -> client.send(instruction())).isInstanceOf(InterbankUnknownOutcomeException.class);

        responder = json(200, "no-json");
        assertThatThrownBy(() -> client.send(instruction())).isInstanceOf(InterbankUnknownOutcomeException.class);
    }

    @Test
    void shouldMapClientErrorsWithoutExposingSensitiveData() {
        responder = json(400, "{\"error\":\"cuenta 31877250 invalida\"}");

        assertThatThrownBy(() -> client.send(instruction()))
                .isInstanceOf(InterbankClientErrorException.class)
                .hasMessageNotContaining("31877250")
                .hasMessageNotContaining("1036654321");
    }

    @Test
    void shouldRequireApiKey() {
        assertThatThrownBy(() -> HttpInterbankPaymentClient.create("http://localhost", "",
                Duration.ofSeconds(1), Duration.ofSeconds(1), null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void paymentInstructionToStringShouldMaskSensitiveData() {
        String text = instruction().toString();

        assertThat(text).doesNotContain("31877250").doesNotContain("1036654321").doesNotContain("150000");
        assertThat(text).contains("7250").contains("4321");
    }
}
