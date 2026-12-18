# Postmortem: degradación de transferencias del 12 de noviembre

| Campo | Valor |
|---|---|
| Fecha | 12 de noviembre |
| Severidad | Alta (afectó las transferencias, que son la operación crítica) |
| Servicio origen | Conciliación empresarial (consulta de movimientos) |
| Servicios afectados | Conciliación empresarial y transferencias |
| Formato | Sin culpables (*blameless*) |

> **Nota sobre los datos:** este documento usa solo la evidencia entregada (planes de consulta de las páginas 310, 1240 y 1900, el timeout HTTP 504, el autoescalado de 4 a 8 réplicas y la saturación de 300/300 conexiones). No se entregaron horas exactas, conteo de transferencias fallidas ni duración total. Esos campos aparecen como **[por confirmar]** y no se rellenaron con valores supuestos.

## 1. Línea de tiempo

Las horas exactas no estaban en la evidencia. Se usa un orden relativo (T0 = inicio de la conciliación).

| Momento | Evento | Evidencia |
|---|---|---|
| T0 [hora por confirmar] | Arranca la conciliación empresarial, que recorre los movimientos de una cuenta recaudadora página a página con `OFFSET`, 500 filas por página | Patrón de consultas |
| T0 + n | Página 310: 155.500 filas examinadas, 500 devueltas, 1.840 ms | Plan de consulta |
| T0 + n | Página 1.240: 620.000 filas examinadas, 500 devueltas, 7.350 ms | Plan de consulta |
| T0 + n | Las peticiones superan el timeout del gateway y el cliente recibe **HTTP 504**. **La consulta sigue ejecutándose en la base de datos** y retiene su conexión | Consultas activas después del 504 |
| T0 + n | La conciliación (o sus reintentos) lanza más páginas profundas. Las conexiones de cada réplica se van ocupando con consultas huérfanas | Pool agotado |
| T0 + n | Página 1.900: 950.000 filas examinadas, 500 devueltas, 14.200 ms | Plan de consulta |
| T0 + n | Las transferencias no consiguen conexión del pool y empiezan a fallar o a vencer por timeout | Transferencias afectadas |
| T0 + n | Por la alta CPU y latencia, el autoescalado sube de **4 a 8 réplicas**. Cada réplica nueva abre su propio pool | Evento de autoescalado |
| T0 + n | La base de datos llega a **300/300 conexiones** y rechaza conexiones nuevas, también las de transferencias | Métrica de conexiones |
| [por confirmar] | Mitigación: detener la conciliación y cancelar las consultas en curso | [por confirmar] |
| [por confirmar] | Recuperación de las transferencias | [por confirmar] |

## 2. Causa raíz

La conciliación empresarial paginaba con **`OFFSET`**. Con `OFFSET`, la base de datos tiene que leer y descartar todas las filas anteriores a la página pedida, así que **el costo de cada página crece en línea recta con su número**, aunque siempre devuelva 500 filas.

La evidencia lo muestra con claridad:

| Página | Filas examinadas | Filas devueltas | Filas examinadas / 500 | Tiempo | µs por fila examinada |
|---:|---:|---:|---:|---:|---:|
| 310 | 155.500 | 500 | 311 | 1.840 ms | ≈ 11,8 |
| 1.240 | 620.000 | 500 | 1.240 | 7.350 ms | ≈ 11,9 |
| 1.900 | 950.000 | 500 | 1.900 | 14.200 ms | ≈ 14,9 |

- Las filas examinadas equivalen a **número de página × 500**. La base lee todo el offset en cada página.
- El costo por fila se mantiene casi igual (≈ 12–15 µs). El tiempo crece por el **volumen leído**, no porque una consulta concreta fuera lenta. En la página 1.900 sube un poco (14,9 µs), lo que encaja con la presión creciente sobre la base.
- Recorrer N páginas cuesta del orden de N²/2 × 500 filas. Si hubiera 1.900 páginas, solo las 1.900 consultas leerían unos **900 millones de filas** en total (estimación aritmética a partir de la misma evidencia).

**Mecanismo que convirtió una consulta lenta en un incidente general:**

1. El timeout HTTP (504) **no cancelaba la consulta en la base de datos**. El cliente se rendía, pero la consulta y su conexión seguían ocupadas.
2. Las consultas de conciliación y las transferencias **compartían el mismo pool sin límites**, así que la conciliación pudo ocupar todas las conexiones.
3. **El autoescalado empeoró el problema:** cada réplica nueva traía su pool, la demanda de conexiones a la base se duplicó y se llegó a 300/300.

## 3. Factores contribuyentes

| # | Factor | Efecto |
|---|---|---|
| 1 | Paginación con `OFFSET` en una tabla de alto volumen (cuentas recaudadoras con 40.000–90.000 movimientos diarios) | Costo de cada página creciendo en línea recta |
| 2 | Sin timeout de consulta en la base de datos, solo timeout HTTP | Consultas huérfanas después del 504 |
| 3 | Sin cancelación cuando el cliente se desconecta | La conexión no se liberaba |
| 4 | Pool compartido sin bulkhead entre consultas pesadas y transferencias | Las transferencias se quedaron sin conexiones |
| 5 | Autoescalado basado en CPU o latencia sin tener en cuenta el límite de la base: `réplicas × tamaño de pool` puede superar las conexiones máximas | Saturación 300/300 |
| 6 | Reintentos del cliente de conciliación ante el 504 [por confirmar] | Más consultas pesadas en paralelo |
| 7 | Sin alertas sobre el uso del pool ni sobre consultas de larga duración | Detección tardía |
| 8 | Sin límite de concurrencia para consultas pesadas por réplica | Muchas páginas profundas a la vez |

## 4. Hipótesis descartadas (con evidencia)

| Hipótesis | Por qué se descarta | Evidencia |
|---|---|---|
| La Red Interbancaria o un sistema externo era lento | El cuello de botella está en consultas de base de datos, no en llamadas externas. El tiempo crece con el número de página | Filas examinadas = página × 500, con tiempo proporcional |
| Faltaba el índice por cuenta | Con un índice, las filas examinadas por página serían constantes (≈ 500). Aquí crecen en línea recta, que es lo propio de `OFFSET`, no de un recorrido completo de la tabla | El crecimiento sigue exactamente el patrón página × 500 |
| Volumen de datos devuelto demasiado alto | Todas las páginas devuelven el mismo número de filas (500) y aun así tardan entre 1,8 y 14,2 s | Filas devueltas constantes |
| Faltaba capacidad de cómputo | Duplicar las réplicas (4 → 8) no mejoró nada; aumentó la presión hasta 300/300 | Evento de autoescalado y saturación posterior |
| Bloqueos causados por las transferencias | El costo por fila es estable (11,8–14,9 µs) y el tiempo se explica solo por las filas leídas. Las transferencias fueron **víctimas** (sin conexión), no la causa | Relación tiempo / filas examinadas. *Inferencia; conviene confirmarla con métricas de espera por bloqueos* |

## 5. Impacto

| Dimensión | Impacto |
|---|---|
| Conciliación empresarial | Respuestas 504; conciliación incompleta |
| Transferencias | Fallos o timeouts por no conseguir conexión del pool. Número de operaciones afectadas: **[por confirmar]** |
| Base de datos | 300/300 conexiones, CPU y E/S ocupadas por lecturas descartadas |
| Infraestructura | Escalado de 4 a 8 réplicas sin beneficio y con más costo |
| Clientes | Transferencias rechazadas o lentas durante la ventana del incidente (**duración por confirmar**) |
| Integridad de datos | **Sin evidencia de pérdida ni de doble débito.** Las transferencias son transaccionales: si no conseguían conexión, no se ejecutaban |

## 6. Acciones correctivas (implementadas en este repositorio)

| Acción | Implementación | Dónde |
|---|---|---|
| Paginación keyset en lugar de `OFFSET` | Cursor `(timestamp, id)` con `WHERE (timestamp < :t) OR (timestamp = :t AND id < :id)`. Cada página lee solo `limite + 1` filas a través del índice | `MovementRepository`, `MovementService` |
| Índice compuesto en el mismo orden de la consulta | `idx_movements_account_timestamp_id (account_number, timestamp DESC, id DESC)`. El plan confirma su uso (`EXPLAIN` en la prueba de carga) | `Movement` |
| Límite de registros por solicitud | `limite` entre 1 y 100 (por defecto 20); fuera de ese rango responde 400 | `MovementService` |
| Sin `COUNT(*)` | Se pide `limite + 1` filas para saber si hay otra página | `MovementService` |
| Timeout de consulta en base de datos | Hint `jakarta.persistence.query.timeout = 2000 ms`. El driver cancela la sentencia (`Statement.setQueryTimeout`) y se responde **503** (`QueryTimeoutException`) | `MovementRepository`, `GlobalExceptionHandler` |
| Timeout transaccional general | `spring.transaction.default-timeout=10` (segundos) | `application.properties` |
| Bulkhead para consultas pesadas | `QueryConcurrencyLimiter`: como máximo 8 consultas de movimientos a la vez por réplica, de un pool de 20, con lo que **reserva 12 conexiones para transferencias**. Sin cupo, falla rápido en 500 ms con **503** | `QueryConcurrencyLimiter` |
| Pool acotado y fallo rápido | `maximum-pool-size=20`, `connection-timeout=3000`, `leak-detection-threshold=10000` | `application.properties` |
| Transacciones cortas en las transferencias | Las llamadas a la Red ocurren fuera de transacciones (Parte 2), así que no retienen conexiones durante el HTTP | `TransferDispatcher` |

**Limitación:** la cancelación ocurre por **timeout de la sentencia en la base de datos**, no cuando el cliente HTTP se desconecta. Para cancelar en ese momento haría falta procesamiento asíncrono o reactivo, y quedó pendiente. En la práctica, el timeout de consulta (2 s) debe ser **menor** que el timeout HTTP del gateway, para que la base libere la conexión antes de que el cliente reciba el 504.

## 7. Acciones preventivas

1. **Regla de capacidad:** `réplicas máximas × maximum-pool-size` debe ser menor que `max_connections` de la base menos una reserva para administración. Con los valores actuales, 8 × 20 = 160 frente a 300. Limitar el autoescalado al máximo que cumpla esta regla.
2. Autoescalar también según la **saturación de la base**, no solo por CPU o latencia de la aplicación.
3. Separar la conciliación empresarial en **otro pool o réplica de lectura**, o en un proceso batch fuera de horas pico con exportación incremental (por ejemplo, por cursor desde la última marca).
4. Revisión de código obligatoria: **prohibir `OFFSET` / `Pageable` con páginas profundas** en tablas de alto volumen (lista de chequeo y regla de análisis estático).
5. Pruebas de carga en el pipeline con volúmenes representativos (mínimo 90.000 movimientos por cuenta y día), con presupuesto de p95.
6. Que los clientes de conciliación usen backoff y no reintenten agresivamente ante 503 o 504.
7. Política de timeouts en cascada: `gateway > aplicación > transacción > consulta`.
8. Probar en un game day el escenario "pool saturado" para verificar que las transferencias siguen operando.

## 8. Métricas y alertas

| Métrica | Fuente | Umbral de alerta |
|---|---|---|
| Conexiones activas / máximas del pool (`hikaricp_connections_active`, `_max`) | Aplicación | > 80 % durante 2 min |
| Hilos esperando conexión (`hikaricp_connections_pending`) | Aplicación | > 0 sostenido 1 min |
| Tiempo de adquisición de conexión (`hikaricp_connections_acquire`) p95 | Aplicación | > 500 ms |
| Conexiones activas en la base (`numbackends` / `max_connections`) | Base de datos | > 70 % aviso, > 85 % crítico |
| Consultas con duración > 2 s | Base de datos (`pg_stat_activity` o equivalente) | > 5 simultáneas |
| Filas examinadas / filas devueltas por consulta | Plan de consulta o slow log | Relación > 100 |
| p95 de `GET /v1/cuentas/{n}/movimientos` | APM | > 300 ms |
| Tasa de 503 por saturación (`QueryCapacityExceededException`) | Aplicación | > 1 % en 5 min |
| Tasa de 504 en el gateway | Gateway | > 0,5 % en 5 min |
| Errores o latencia de `POST /v1/transferencias` | APM | Tasa de error > 1 % o p95 > 1 s: **página al on-call** |
| Réplicas activas × tamaño de pool frente a `max_connections` | Plataforma | > 80 % del máximo de la base |
| Fugas de conexión (`leak-detection-threshold`) | Logs | Cualquier ocurrencia |

