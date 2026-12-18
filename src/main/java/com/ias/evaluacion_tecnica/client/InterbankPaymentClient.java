package com.ias.evaluacion_tecnica.client;

/**
 * Contrato con la Red Interbancaria.
 * <ul>
 *   <li>{@link InterbankUnavailableException}: la Red respondio 5xx (ej. 503); reintentar con backoff.</li>
 *   <li>{@link InterbankUnknownOutcomeException}: timeout o respuesta ilegible; el resultado es desconocido.</li>
 *   <li>{@link InterbankClientErrorException}: la Red rechazo la solicitud (4xx); no reintentar automaticamente.</li>
 * </ul>
 */
public interface InterbankPaymentClient {

    NetworkPaymentStatus send(PaymentInstruction instruction);

    NetworkPaymentStatus query(String reference);
}
