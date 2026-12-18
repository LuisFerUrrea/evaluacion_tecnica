# evaluacion_tecnica - Transferencias interbancarias (Parte 1)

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

## Alcance

Solo incluye la Parte 1. La integración con la Red Interbancaria no está implementada: las transferencias quedan en estado `REGISTRADA`.

