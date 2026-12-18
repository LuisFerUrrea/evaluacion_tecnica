# Guía de extensión: agregar `GET /v1/cuentas/{numero}/saldo-disponible`

Guía para un desarrollador que se incorpora al proyecto. Explica **cómo** agregar el endpoint siguiendo la arquitectura MVC por capas actual. **El endpoint no está implementado**; esta guía solo documenta los pasos.

## 0. Antes de empezar

- Lee `README.md` (arquitectura y convenciones) y `.github/copilot-instructions.md`.
- Ejecuta `gradlew.bat clean test` y confirma que todo pasa **antes** de tocar código.
- Trabaja en una rama: `git checkout -b feat/available-balance-endpoint`.
- Todo el código va en inglés (clases, métodos, variables, pruebas). Los nombres JSON y los mensajes al usuario van en español, igual que el resto de la API.

## 1. Archivos que debes crear o modificar

| Acción | Archivo | Para qué |
|---|---|---|
| Crear | `src/main/java/com/ias/evaluacion_tecnica/dto/AvailableBalanceResponse.java` | DTO de respuesta |
| Crear | `src/main/java/com/ias/evaluacion_tecnica/service/AccountBalanceService.java` | Lógica: propiedad de la cuenta y cálculo |
| Modificar | `src/main/java/com/ias/evaluacion_tecnica/controller/AccountController.java` | Exponer el endpoint |
| Crear | `src/test/java/com/ias/evaluacion_tecnica/service/AccountBalanceServiceTest.java` | Pruebas unitarias |
| Modificar | `README.md` | Documentar el endpoint |

**No necesitas tocar:**
- `Account`: ya tiene `availableBalance()`.
- `AccountRepository`: `findById` es suficiente.
- `GlobalExceptionHandler`: ya mapea 403 y 404.
- `build.gradle`: no hacen falta dependencias.

## 2. DTO de respuesta

Usa un `record` y **no expongas la entidad `Account`**. Devuelve solo lo necesario.

```java
package com.ias.evaluacion_tecnica.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;

public record AvailableBalanceResponse(
        @JsonProperty("numero_cuenta") String accountNumber,
        @JsonProperty("saldo_contable") BigDecimal accountingBalance,
        @JsonProperty("saldo_canje") BigDecimal clearingBalance,
        @JsonProperty("valor_retenido") BigDecimal heldAmount,
        @JsonProperty("saldo_disponible") BigDecimal availableBalance
) {
}
```

Puntos clave:
- Montos siempre en `BigDecimal`, nunca `double`.
- `@JsonProperty` mantiene el JSON en español, como el resto de la API.
- Si negocio decide que solo se muestra el disponible, deja únicamente `numero_cuenta` y `saldo_disponible`. Menos datos expuestos es más seguro.

## 3. Servicio

```java
package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.dto.AvailableBalanceResponse;
import com.ias.evaluacion_tecnica.exception.ForbiddenAccessException;
import com.ias.evaluacion_tecnica.exception.ResourceNotFoundException;
import com.ias.evaluacion_tecnica.model.Account;
import com.ias.evaluacion_tecnica.repository.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountBalanceService {

    private final AccountRepository accountRepository;

    public AccountBalanceService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public AvailableBalanceResponse getAvailableBalance(String clientId, String accountNumber) {
        Account account = accountRepository.findById(accountNumber)
                .orElseThrow(() -> new ResourceNotFoundException("La cuenta no existe"));
        if (!account.getClientId().equals(clientId)) {
            throw new ForbiddenAccessException("La cuenta no pertenece al cliente");
        }
        return new AvailableBalanceResponse(account.getAccountNumber(), account.getAccountingBalance(),
                account.getClearingBalance(), account.getHeldAmount(), account.availableBalance());
    }
}
```

Reglas:
- **Inyección por constructor**, nunca `@Autowired` en el campo.
- `@Transactional(readOnly = true)`: es una lectura.
- **No uses `findByIdForUpdate`**. Ese método toma un bloqueo pesimista y solo sirve cuando se va a modificar la cuenta. Usarlo aquí bloquearía las transferencias sin necesidad.
- No uses `Optional.get()`; usa `orElseThrow`.

## 4. Controller

Agrega el método en el `AccountController` existente. No crees otro controller para el mismo recurso `/v1/cuentas`.

```java
// Nuevo campo e inyección por constructor (junto a MovementService)
private final AccountBalanceService accountBalanceService;

public AccountController(MovementService movementService, AccountBalanceService accountBalanceService) {
    this.movementService = movementService;
    this.accountBalanceService = accountBalanceService;
}

@GetMapping("/{numero}/saldo-disponible")
public AvailableBalanceResponse getAvailableBalance(
        @RequestHeader(TransferController.CLIENT_HEADER) String clientId,
        @PathVariable("numero") String accountNumber) {
    return accountBalanceService.getAvailableBalance(clientId, accountNumber);
}
```

El controller **no** contiene lógica: recibe, delega y devuelve. Devolver el DTO directamente responde **200 OK**.

## 5. Validación de propiedad

- El cliente se identifica con el header `X-Cliente-Id`, el mismo que usan los demás endpoints (`TransferController.CLIENT_HEADER`).
- La validación va en el **servicio**, no en el controller, para que también la cubran las pruebas unitarias.
- Orden de las comprobaciones:
  1. La cuenta existe; si no, **404**.
  2. Pertenece al cliente; si no, **403**.

  Es el mismo orden que usa `MovementService` y conviene ser consistente.
- Si falta el header, Spring responde **400** automáticamente (`@RequestHeader` es obligatorio por defecto).

> Si en el futuro se agregan más endpoints por cuenta, considera extraer un método reutilizable (por ejemplo `AccountAccessService.requireOwnedAccount(clientId, accountNumber)`) para no duplicar la validación. Hazlo solo cuando realmente haya duplicación.

## 6. Cálculo del saldo disponible

La regla ya existe en `Account.availableBalance()`:

```
saldo disponible = saldo contable - saldo en canje - valor retenido
```

- **Reutiliza ese método**; no copies la fórmula en el servicio. Si la regla cambia, se cambia en un solo lugar y también afecta a la validación de fondos de las transferencias.
- No apliques GMF: el GMF solo se calcula al transferir.
- El resultado puede ser **negativo** si hay canje o retenciones altas. Devuélvelo tal cual; no lo fuerces a cero sin una regla de negocio explícita.

Ejemplos con los datos iniciales:

| Cuenta | Contable | Canje | Retenido | Disponible |
|---|---:|---:|---:|---:|
| 4010000011 | 1.500.000,00 | 600.000,00 | 0,00 | **900.000,00** |
| 4010000045 | 3.200.000,00 | 0,00 | 1.200.000,00 | **2.000.000,00** |
| 4010000060 | 750.000,00 | 250.000,00 | 0,00 | **500.000,00** |

## 7. Manejo de errores

No crees excepciones nuevas. `GlobalExceptionHandler` ya convierte las existentes en `application/problem+json`:

| Situación | Excepción | HTTP |
|---|---|---|
| Falta `X-Cliente-Id` | (Spring) | 400 |
| Cuenta inexistente | `ResourceNotFoundException` | 404 |
| Cuenta de otro cliente | `ForbiddenAccessException` | 403 |

- No uses `try/catch` en el controller ni en el servicio.
- Los mensajes no deben incluir datos sensibles. Por ejemplo, "La cuenta no pertenece al cliente", y **no** "La cuenta 4010000011 pertenece a CLI-1001".
- **Una cuenta BLOQUEADA sí puede consultar su saldo**: el bloqueo impide transferir, no consultar. Valida esta decisión con negocio antes de cambiarla.

## 8. Pruebas unitarias

Sigue el patrón de `MovementServiceTest`: JUnit 5 + Mockito, estructura **Arrange / Act / Assert** y nombres descriptivos en inglés.

```java
@ExtendWith(MockitoExtension.class)
class AccountBalanceServiceTest {

    @Mock
    private AccountRepository accountRepository;
    @InjectMocks
    private AccountBalanceService accountBalanceService;

    @Test
    void shouldReturnAvailableBalanceSubtractingClearingAndHeldAmounts() {
        Account account = new Account("4010000011", "CLI-1001", "AHORROS", AccountStatus.ACTIVA,
                new BigDecimal("1500000.00"), new BigDecimal("600000.00"), new BigDecimal("0.00"), false);
        when(accountRepository.findById("4010000011")).thenReturn(Optional.of(account));

        AvailableBalanceResponse response = accountBalanceService.getAvailableBalance("CLI-1001", "4010000011");

        assertThat(response.availableBalance()).isEqualByComparingTo("900000.00");
    }

    @Test
    void shouldSubtractHeldAmount() { /* cuenta 4010000045: 3.200.000 - 1.200.000 = 2.000.000 */ }

    @Test
    void shouldRejectQueryFromNonOwner() { /* espera ForbiddenAccessException */ }

    @Test
    void shouldReturnNotFoundWhenAccountDoesNotExist() { /* findById vacío; espera ResourceNotFoundException */ }

    @Test
    void shouldAllowBlockedAccountToQueryBalance() { /* status BLOQUEADA; responde sin error */ }
}
```

Recomendaciones:
- Compara montos con `isEqualByComparingTo`, no con `isEqualTo` (`1500000.00` y `1500000` tienen distinta escala).
- Verifica que **no** se llame a `findByIdForUpdate`:
  ```java
  verify(accountRepository, never()).findByIdForUpdate(any());
  ```
- Opcional: una prueba del controller con `@WebMvcTest(AccountController.class)` y `MockMvc` que verifique la ruta, el header y el JSON (`$.saldo_disponible`).
- Al terminar, ejecuta `gradlew.bat clean test` y confirma que **todas** las pruebas pasan, las tuyas y las existentes.

## 9. Ejemplo de respuesta

Solicitud:

```
GET /v1/cuentas/4010000011/saldo-disponible
X-Cliente-Id: CLI-1001
```

Respuesta **200 OK**:

```json
{
  "numero_cuenta": "4010000011",
  "saldo_contable": 1500000.00,
  "saldo_canje": 600000.00,
  "valor_retenido": 0.00,
  "saldo_disponible": 900000.00
}
```

Respuesta **403** (otro cliente):

```json
{
  "type": "about:blank",
  "title": "Acceso no autorizado",
  "status": 403,
  "detail": "La cuenta no pertenece al cliente",
  "instance": "/v1/cuentas/4010000011/saldo-disponible"
}
```

Respuesta **404** (cuenta inexistente):

```json
{
  "type": "about:blank",
  "title": "Recurso no encontrado",
  "status": 404,
  "detail": "La cuenta no existe",
  "instance": "/v1/cuentas/9999999999/saldo-disponible"
}
```

Si la cuenta tuvo transferencias, el saldo contable que se muestra es el actual: ya incluye los débitos y los reversos registrados.

## Lista de chequeo final

- [ ] DTO como `record`, montos en `BigDecimal`, sin exponer la entidad.
- [ ] Servicio con inyección por constructor y `@Transactional(readOnly = true)`.
- [ ] Sin bloqueo pesimista.
- [ ] Propiedad validada en el servicio (404 antes que 403).
- [ ] Cálculo reutilizando `Account.availableBalance()`.
- [ ] Sin `try/catch` innecesarios ni datos sensibles en los mensajes.
- [ ] Pruebas: caso exitoso, valor retenido, cliente no propietario, cuenta inexistente y cuenta bloqueada.
- [ ] `gradlew.bat clean test` en verde.
- [ ] README actualizado con el endpoint.
- [ ] Commit en inglés: `feat: add available balance endpoint`.

