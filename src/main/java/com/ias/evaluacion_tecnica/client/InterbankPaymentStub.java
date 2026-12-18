package com.ias.evaluacion_tecnica.client;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Red Interbancaria simulada en memoria. Igual que la Red real, es idempotente por referencia:
 * un segundo POST con una referencia ya registrada devuelve el estado existente.
 */
public class InterbankPaymentStub implements InterbankPaymentClient {

    public enum Behavior {
        ACCEPT,
        REJECT,
        IN_PROCESS,
        UNAVAILABLE,
        SLOW,
        TIMEOUT
    }

    private final Map<String, NetworkPaymentStatus> payments = new ConcurrentHashMap<>();
    private final Queue<Behavior> scriptedBehaviors = new ConcurrentLinkedQueue<>();
    private final List<String> sentReferences = new CopyOnWriteArrayList<>();
    private final Duration readTimeout;
    private volatile Behavior defaultBehavior;
    private volatile Duration slowDelay;
    private volatile NetworkPaymentStatus timeoutOutcome = NetworkPaymentStatus.ACEPTADO;
    private volatile boolean queryUnavailable;
    private volatile Consumer<PaymentInstruction> sendListener = instruction -> { };

    public InterbankPaymentStub(Behavior defaultBehavior, Duration slowDelay, Duration readTimeout) {
        this.defaultBehavior = defaultBehavior;
        this.slowDelay = slowDelay;
        this.readTimeout = readTimeout;
    }

    @Override
    public NetworkPaymentStatus send(PaymentInstruction instruction) {
        sentReferences.add(instruction.reference());
        sendListener.accept(instruction);
        Behavior behavior = nextBehavior();
        NetworkPaymentStatus existing = payments.get(instruction.reference());
        if (existing != null && behavior != Behavior.UNAVAILABLE && behavior != Behavior.TIMEOUT) {
            return existing;
        }
        return switch (behavior) {
            case ACCEPT -> register(instruction, NetworkPaymentStatus.ACEPTADO);
            case REJECT -> register(instruction, NetworkPaymentStatus.RECHAZADO);
            case IN_PROCESS -> register(instruction, NetworkPaymentStatus.EN_PROCESO);
            case UNAVAILABLE -> throw new InterbankUnavailableException(503);
            case SLOW -> slowResponse(instruction);
            case TIMEOUT -> timeout(instruction);
        };
    }

    @Override
    public NetworkPaymentStatus query(String reference) {
        if (queryUnavailable) {
            throw new InterbankUnavailableException(503);
        }
        return payments.getOrDefault(reference, NetworkPaymentStatus.NO_EXISTE);
    }

    public void enqueue(Behavior... behaviors) {
        scriptedBehaviors.addAll(List.of(behaviors));
    }

    public void setDefaultBehavior(Behavior behavior) {
        this.defaultBehavior = behavior;
    }

    public void setSlowDelay(Duration slowDelay) {
        this.slowDelay = slowDelay;
    }

    /** Estado que la Red registra cuando el POST expira; null simula que la solicitud nunca llego. */
    public void setTimeoutOutcome(NetworkPaymentStatus timeoutOutcome) {
        this.timeoutOutcome = timeoutOutcome;
    }

    public void setQueryUnavailable(boolean queryUnavailable) {
        this.queryUnavailable = queryUnavailable;
    }

    public void setPaymentStatus(String reference, NetworkPaymentStatus status) {
        payments.put(reference, status);
    }

    public void setSendListener(Consumer<PaymentInstruction> sendListener) {
        this.sendListener = sendListener;
    }

    public List<String> sentReferences() {
        return List.copyOf(sentReferences);
    }

    public void reset(Behavior behavior) {
        payments.clear();
        scriptedBehaviors.clear();
        sentReferences.clear();
        defaultBehavior = behavior;
        timeoutOutcome = NetworkPaymentStatus.ACEPTADO;
        queryUnavailable = false;
        sendListener = instruction -> { };
    }

    private Behavior nextBehavior() {
        Behavior scripted = scriptedBehaviors.poll();
        return scripted != null ? scripted : defaultBehavior;
    }

    private NetworkPaymentStatus register(PaymentInstruction instruction, NetworkPaymentStatus status) {
        NetworkPaymentStatus previous = payments.putIfAbsent(instruction.reference(), status);
        return previous != null ? previous : status;
    }

    private NetworkPaymentStatus slowResponse(PaymentInstruction instruction) {
        Duration delay = slowDelay;
        sleep(delay.compareTo(readTimeout) < 0 ? delay : readTimeout);
        NetworkPaymentStatus status = register(instruction, NetworkPaymentStatus.ACEPTADO);
        if (delay.compareTo(readTimeout) >= 0) {
            throw new InterbankUnknownOutcomeException("Timeout esperando respuesta de la Red Interbancaria");
        }
        return status;
    }

    private NetworkPaymentStatus timeout(PaymentInstruction instruction) {
        NetworkPaymentStatus outcome = timeoutOutcome;
        if (outcome != null) {
            register(instruction, outcome);
        }
        throw new InterbankUnknownOutcomeException("Timeout esperando respuesta de la Red Interbancaria");
    }

    private void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new InterbankUnknownOutcomeException("Llamada interrumpida", ex);
        }
    }
}
