# evaluacion_tecnica - Transferencias interbancarias (Partes 1, 2 y 3)

Servicio REST que registra transferencias interbancarias. Debita el valor y el GMF de la cuenta origen, aplica idempotencia y permite consultar movimientos con paginación por cursor.

## Tecnologías

- Java 21
- Spring Boot 4 (Web MVC, Data JPA, Validation)
- Gradle (Wrapper)
- H2 en memoria
- JUnit 5 + Mockito + AssertJ
- Lombok

## Arquitectura

MVC por capas en `com.ias.evaluacion_tecnica`:

| Paquete      | Responsabilidad                                                        |
|--------------|------------------------------------------------------------------------|
| `controller` | Endpoints REST, headers y validación de DTOs                           |
| `service`    | Reglas de negocio, GMF, idempotencia, transacciones y paginación       |
| `repository` | Spring Data JPA (bloqueo pesimista y consultas keyset)                 |
| `model`      | Entidades `Account`, `Movement`, `Transfer` y enums de estado          |
| `dto`        | Request/Response (records)                                             |
| `exception`  | Excepciones de dominio y `GlobalExceptionHandler` (ProblemDetail)      |

### Decisiones clave

- **Concurrencia**: `AccountRepository.findByIdForUpdate` usa `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`). Todo `createTransfer` se ejecuta en una sola transacción.
- **Idempotencia**: hay una restricción única `(client_id, idempotency_key)` y un fingerprint SHA-256 del cuerpo canonicalizado. La clave se busca **después** de bloquear la cuenta, así que las solicitudes concurrentes con la misma clave se serializan. Si se repite el mismo cuerpo, se devuelve la transferencia original. Si el cuerpo es distinto, se responde `409`. Si dos solicitudes chocan en la restricción única, también se traduce a `409`.
- **GMF**: `valor * 0.004` redondeado HALF_UP a 2 decimales. Es 0 si la cuenta está exenta.
- **Saldo disponible**: `saldo_contable - saldo_canje - valor_retenido`.
- **Movimientos**: se crean dos débitos (`TRANSFERENCIA INTERBANCARIA` y `GMF 4X1000`) con la misma referencia `TRF-XXXXXXXX`.
- **Paginación keyset**: se ordena por `timestamp DESC, id DESC` y el cursor es Base64URL de `timestamp|id`. No usa OFFSET ni COUNT. Se consulta `limite + 1` para saber si hay más páginas. El índice `idx_movements_account_timestamp_id` es `(account_number, timestamp, id)`.
- **Fechas**: `desde` y `hasta` (`yyyy-MM-dd`) se interpretan en `America/Bogota` como un rango inclusivo por día.

## Ejecución

```cmd
gradlew.bat clean build
gradlew.bat bootRun
```

La aplicación arranca en `http://localhost:8080`.

### H2

- Consola: `http://localhost:8080/h2-console`
- JDBC URL: `jdbc:h2:mem:bankdb`, usuario `sa`, sin contraseña.
- Las tablas se crean automáticamente (`ddl-auto=create-drop`). `data.sql` carga las 8 cuentas y los 12 movimientos del enunciado.

## Endpoints

### POST /v1/transferencias

Headers obligatorios: `X-Cliente-Id` e `Idempotency-Key` (UUID).

```bash
curl -X POST http://localhost:8080/v1/transferencias \
  -H "Content-Type: application/json" \
  -H "X-Cliente-Id: CLI-1001" \
  -H "Idempotency-Key: 6f1c2a52-0e5b-4a8e-9a39-2b1f2f5b8c11" \
  -d '{"cuenta_origen":"4010000011","banco_destino":"0071","cuenta_destino":"31877250","tipo_documento_beneficiario":"CC","numero_documento_beneficiario":"1036654321","nombre_beneficiario":"Juan Perez","valor":150000}'
```

Respuesta `201`:

```json
{ "id": "3b0e...", "estado": "REGISTRADA", "valor": 150000, "gmf": 600.00,
  "cuenta_origen": "4010000011", "banco_destino": "0071", "cuenta_destino": "31877250",
  "fecha_creacion": "2026-12-18T16:00:00" }
```

### GET /v1/transferencias/{id}

Requiere el header `X-Cliente-Id`. Responde `200`. Si la transferencia es de otro cliente, responde `403`; si no existe, `404`.

### GET /v1/cuentas/{numero}/movimientos

Header: `X-Cliente-Id`. Parámetros opcionales: `desde`, `hasta` (`yyyy-MM-dd`), `cursor` y `limite` (por defecto 20, máximo 100).

```bash
curl "http://localhost:8080/v1/cuentas/4010000011/movimientos?limite=2" -H "X-Cliente-Id: CLI-1001"
```

```json
{
  "movimientos": [
    { "id": "M-000104", "fecha_hora": "2026-11-03T10:05:47-05:00", "tipo": "CREDITO",
      "concepto": "CONSIGNACION CHEQUE", "valor": 600000.00, "referencia": "CHQ-55310" },
    { "id": "M-000103", "fecha_hora": "2026-11-02T19:40:03-05:00", "tipo": "DEBITO",
      "concepto": "GMF 4X1000", "valor": 1000.00, "referencia": "TRF-7Q2K9M" }
  ],
  "siguiente_cursor": "MjAyNi0xMS0wM1QwMDo0MDowM1p8TS0wMDAxMDM"
}
```

## Errores (application/problem+json)

| Código | Caso                                                                                 |
|--------|--------------------------------------------------------------------------------------|
| 400    | Validación de cuerpo, headers, UUID, cursor, límite o rango de fechas                |
| 403    | El cliente no es propietario de la cuenta o de la transferencia                     |
| 404    | La cuenta o la transferencia no existe                                               |
| 409    | `Idempotency-Key` reutilizada con un cuerpo diferente                                |
| 422    | `codigo`: `FONDOS_INSUFICIENTES`, `CUENTA_BLOQUEADA`, `VALOR_FUERA_DE_RANGO`         |

```json
{ "type": "about:blank", "title": "Regla de negocio incumplida", "status": 422,
  "detail": "Saldo disponible insuficiente para valor + GMF", "codigo": "FONDOS_INSUFICIENTES" }
```

## Pruebas

```cmd
gradlew.bat clean test
```

- `TransferServiceTest`: transferencia exitosa, GMF normal, cuenta exenta, fondos insuficientes (incluye el valor retenido y el caso límite exacto), cuenta bloqueada, valor fuera de rango, cliente no propietario, idempotencia con el mismo cuerpo y con un cuerpo diferente, fingerprint determinístico y consulta de transferencia (200/403/404).
- `MovementServiceTest`: primera página y página siguiente por keyset, zona horaria, límite máximo, cursor inválido, rango invertido, cliente no propietario y cuenta inexistente.
- `EvaluacionTecnicaApplicationTests`: carga del contexto y de `data.sql`.

## Parte 2: Integración con la Red Interbancaria

### Componentes

| Clase | Responsabilidad |
|---|---|
| `client.InterbankPaymentClient` | Contrato: `send` (POST /pagos) y `query` (GET /pagos/{referencia}) |
| `client.HttpInterbankPaymentClient` | Cliente HTTP real con `X-Api-Key`, timeouts y mTLS opcional |
| `client.InterbankPaymentStub` | Red simulada, configurable: ACCEPT, REJECT, IN_PROCESS, UNAVAILABLE (503), SLOW y TIMEOUT |
| `service.TransferDispatchStateService` | Transiciones de estado en transacciones cortas: reclamar, aplicar, reversar, reintentar y conciliar |
| `service.TransferDispatcher` | Orquesta las llamadas a la Red **fuera** de cualquier transacción |
| `service.TransferDispatchScheduler` | Revisa periódicamente las transferencias pendientes (outbox) |

### Flujo (outbox simplificado)

1. `POST /v1/transferencias` hace el débito y guarda la transferencia en `REGISTRADA` con una `network_reference` única de 20 caracteres alfanuméricos. Todo ocurre en una sola transacción. **No se llama a la Red.**
2. El scheduler toma las transferencias pendientes. Para cada una, una transacción corta la bloquea, incrementa los intentos, asigna un *lease* y la pasa a `EN_PROCESO`. Luego hace commit.
3. Ya fuera de la transacción, se envía `POST /pagos` con la misma referencia de siempre.
4. Según la respuesta, otra transacción corta aplica el resultado:
   - `ACEPTADO`: pasa a `APLICADA`.
   - `RECHAZADO`: pasa a `RECHAZADA` y genera dos movimientos CREDITO (`REVERSO TRANSFERENCIA RECHAZADA` y `REVERSO GMF 4X1000`). Una marca `reversed` evita un segundo reverso.
   - `EN_PROCESO`: sigue pendiente y se consulta después con `GET /pagos/{ref}`.
   - 503: se reintenta con backoff exponencial (`initial-backoff * 2^(n-1)`, con tope `max-backoff`).
   - Timeout o respuesta ilegible: el resultado se considera desconocido. **Nunca se reenvía directamente**; el siguiente ciclo consulta primero `GET /pagos/{ref}`.
   - `NO_EXISTE`: se reenvía con la misma referencia, pero solo dentro de la ventana de 24 h. Fuera de ella, la transferencia se marca para conciliación manual.
5. Al llegar a `max-attempts`, o ante un 4xx, la transferencia se marca con `requires_reconciliation`. Deja de reintentarse y **nunca se reversa automáticamente**.
6. Una transferencia `APLICADA` nunca se reversa. Si llega un rechazo tardío, solo se marca para conciliación.

### Configuración

| Variable de entorno | Uso |
|---|---|
| `INTERBANK_MODE` | `stub` (por defecto) o `http` |
| `INTERBANK_BASE_URL` | URL base de la Red |
| `INTERBANK_API_KEY` | Valor del header `X-Api-Key`. Es obligatoria en modo `http` y no se guarda en el repositorio |
| `INTERBANK_SSL_BUNDLE` | Nombre del SSL bundle para mTLS (por ejemplo `interbank`) |
| `INTERBANK_KEYSTORE_PATH` / `_PASSWORD` | Certificado de cliente PKCS12 (ver los comentarios en `application.properties`) |
| `INTERBANK_TRUSTSTORE_PATH` / `_PASSWORD` | CA de la Red |

Otros parámetros (`interbank.dispatcher.*` e `interbank.stub.*`) están en `application.properties`.

### Seguridad

- Los secretos solo llegan por variables de entorno.
- Rotación de credenciales cada **90 días**:
  1. Generar una nueva API key y un nuevo certificado de cliente.
  2. Registrarlos en la Red mientras siguen vigentes los anteriores.
  3. Actualizar las variables de entorno o el gestor de secretos y reiniciar.
  4. Revocar las credenciales anteriores.
  5. Registrar la fecha de la próxima rotación.
- Los logs solo incluyen el id de la transferencia, la referencia y las cuentas enmascaradas (`******4321`), mediante `SensitiveDataMasker`. Los `toString` de los DTOs externos ocultan cuentas, documentos y valores.
- Los errores de la Red se traducen a excepciones sin el cuerpo de la respuesta.

### Pruebas de la Parte 2

- `TransferDispatcherIntegrationTest` (Spring + H2 + stub): pago aceptado, rechazo con reverso del valor y del GMF, prevención de doble reverso, no reversar una transferencia APLICADA, timeout seguido de consulta sin reenvío, NO_EXISTE con reenvío usando la misma referencia, respuesta lenta, 503 con reintento, máximo de reintentos, EN_PROCESO, ventana de 24 h y prevención de doble envío concurrente.
- `HttpInterbankPaymentClientContractTest`: levanta un servidor HTTP real local y valida la ruta, el método, los headers (`X-Api-Key`, `Content-Type` y `Accept`), los campos JSON, la interpretación de los estados (incluido 404 como NO_EXISTE) y el mapeo de 503, timeout, 4xx y respuestas inválidas.
- `RetryBackoffTest`: backoff exponencial, enmascaramiento y formato de la referencia.

## Parte 3: Incidente, riesgos, guía y rendimiento

Documentos:
- `INCIDENTE.md`: postmortem del 12 de noviembre (paginación profunda con OFFSET y pool agotado).
- `RIESGOS.md`: matriz de riesgos con mitigación y riesgo residual.
- `GUIA-EXTENSION.md`: cómo agregar `GET /v1/cuentas/{numero}/saldo-disponible` (solo documentado, no implementado).

### Prevención en código

| Medida | Dónde |
|---|---|
| Paginación keyset `(timestamp, id)`, sin OFFSET ni COUNT | `MovementRepository`, `MovementService` |
| Índice `(account_number, timestamp DESC, id DESC)` | `Movement` |
| `limite` máximo 100 | `MovementService` |
| Timeout de consulta 2 s (cancela la sentencia en BD) → 503 | `MovementRepository`, `GlobalExceptionHandler` |
| Timeout transaccional 10 s, pool 20, `connection-timeout` 3 s, detección de fugas | `application.properties` |
| Bulkhead: máx. 8 consultas de movimientos simultáneas por réplica; sin cupo en 500 ms → 503 | `QueryConcurrencyLimiter` |

No se agregaron endpoints públicos.

### Prueba de carga de `GET /v1/cuentas/{numero}/movimientos`

`MovementsLoadTest` (etiqueta `performance`, excluida de `gradlew.bat test`):
- Levanta la aplicación en un puerto aleatorio con una base H2 **aislada** (`perfdb`); `data.sql` no se modifica.
- Inserta una cuenta sintética `9990000001` (`PERF-0001`) con **90.000 movimientos** en un día (tope del rango 40.000–90.000), varios por segundo para ejercitar el desempate por `id`.
- Recorre 50 páginas para obtener cursores reales y reparte las solicitudes entre ellos (incluye páginas profundas).
- 200 solicitudes de calentamiento y luego mide **2.000 solicitudes** HTTP reales con **concurrencia 8** y `limite=100`.
- Escribe el resultado en `build/perf-results.txt` y falla si hay errores o si p95 > 300 ms.

Comandos:

```cmd
gradlew.bat performanceTest
gradlew.bat performanceTest -Dperf.movements=40000 -Dperf.requests=1000 -Dperf.concurrency=4
```

**Resultados reales** (equipo de desarrollo Windows, H2 en memoria, todo en el mismo proceso):

| Ejecución | Índice | Movimientos | Solicitudes | Concurrencia | p50 | p95 | p99 | Máx. | RPS | Errores |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | `(account, timestamp, id)` ASC | 90.000 | 2.000 | 8 | 184,1 ms | 372,8 ms | 593,7 ms | 990,3 ms | 38,2 | 0 |
| 2 | `(account, timestamp DESC, id DESC)` | 90.000 | 2.000 | 8 | 154,9 ms | 309,2 ms | 417,1 ms | 810,8 ms | 46,2 | 0 |
| 3 | DESC (repetición, con `EXPLAIN`) | 90.000 | 2.000 | 8 | 161,7 ms | 333,9 ms | 518,7 ms | 882,7 ms | 43,1 | 0 |

**Conclusión: el objetivo p95 ≤ 300 ms NO se cumplió** en este entorno (el mejor p95 fue 309,2 ms) y `performanceTest` termina en FAILED por esa aserción. Hubo 0 errores en todas las ejecuciones.

Lo que se verificó:
- El `EXPLAIN` confirma que H2 usa `IDX_MOVEMENTS_ACCOUNT_TIMESTAMP_ID` con `FETCH FIRST 101 ROWS ONLY`; no hay recorrido de tabla ni OFFSET.
- Cambiar el índice al orden descendente de la consulta mejoró p95 de 372,8 a 309,2–333,9 ms.

Limitaciones (no se midieron por separado, son hipótesis para investigar):
- El generador de carga, Tomcat y H2 comparten la misma JVM y CPU del portátil, así que la latencia incluye la contención del propio cliente.
- H2 en memoria no representa el motor productivo.
- Cada solicitud también valida la propiedad de la cuenta y serializa 100 movimientos a JSON.

Siguiente paso recomendado: repetir la prueba contra la base de datos productiva (o equivalente) con el generador en otra máquina, y perfilar una solicitud para separar el tiempo de BD, de serialización y de cola.

## Alcance

No se agregaron endpoints públicos nuevos en las Partes 2 y 3. La integración con la Red se ejecuta en segundo plano.
