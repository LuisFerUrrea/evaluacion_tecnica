package com.ias.evaluacion_tecnica.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "interbank.dispatcher.enabled", havingValue = "true")
public class TransferDispatchScheduler {

    private final TransferDispatcher dispatcher;

    public TransferDispatchScheduler(TransferDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelayString = "${interbank.dispatcher.poll-interval-ms}",
            initialDelayString = "${interbank.dispatcher.poll-interval-ms}")
    public void dispatchPending() {
        dispatcher.processPending();
    }
}

