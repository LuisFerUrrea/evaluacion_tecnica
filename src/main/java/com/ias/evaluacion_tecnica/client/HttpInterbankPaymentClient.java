package com.ias.evaluacion_tecnica.client;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import javax.net.ssl.SSLContext;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.function.Supplier;

public class HttpInterbankPaymentClient implements InterbankPaymentClient {

    public static final String API_KEY_HEADER = "X-Api-Key";
    static final String PAYMENTS_PATH = "/pagos";

    private final RestClient restClient;

    public HttpInterbankPaymentClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public static HttpInterbankPaymentClient create(String baseUrl, String apiKey, Duration connectTimeout,
                                                    Duration readTimeout, SSLContext sslContext) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("INTERBANK_API_KEY no configurada");
        }
        HttpClient.Builder httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout);
        if (sslContext != null) {
            httpClient.sslContext(sslContext);
        }
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient.build());
        requestFactory.setReadTimeout(readTimeout);
        RestClient restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .defaultHeader(API_KEY_HEADER, apiKey)
                .build();
        return new HttpInterbankPaymentClient(restClient);
    }

    @Override
    public NetworkPaymentStatus send(PaymentInstruction instruction) {
        return execute(() -> restClient.post()
                .uri(PAYMENTS_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(InterbankPaymentRequest.from(instruction))
                .retrieve()
                .body(InterbankPaymentResponse.class), false);
    }

    @Override
    public NetworkPaymentStatus query(String reference) {
        return execute(() -> restClient.get()
                .uri(PAYMENTS_PATH + "/{referencia}", reference)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(InterbankPaymentResponse.class), true);
    }

    private NetworkPaymentStatus execute(Supplier<InterbankPaymentResponse> call, boolean notFoundMeansMissing) {
        try {
            return parse(call.get());
        } catch (HttpServerErrorException ex) {
            throw new InterbankUnavailableException(ex.getStatusCode().value());
        } catch (HttpClientErrorException ex) {
            if (notFoundMeansMissing && ex.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return NetworkPaymentStatus.NO_EXISTE;
            }
            throw new InterbankClientErrorException(ex.getStatusCode().value());
        } catch (ResourceAccessException ex) {
            throw new InterbankUnknownOutcomeException("Sin respuesta de la Red Interbancaria", ex);
        } catch (RestClientException ex) {
            throw new InterbankUnknownOutcomeException("Respuesta ilegible de la Red Interbancaria", ex);
        }
    }

    private NetworkPaymentStatus parse(InterbankPaymentResponse response) {
        if (response == null || response.status() == null) {
            throw new InterbankUnknownOutcomeException("Respuesta sin estado de la Red Interbancaria");
        }
        try {
            return NetworkPaymentStatus.valueOf(response.status());
        } catch (IllegalArgumentException ex) {
            throw new InterbankUnknownOutcomeException("Estado desconocido de la Red Interbancaria");
        }
    }
}
