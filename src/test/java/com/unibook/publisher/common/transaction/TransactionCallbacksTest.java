package com.unibook.publisher.common.transaction;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TransactionCallbacksTest {

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    @DisplayName("Без активної транзакції дія виконується одразу")
    void runAfterCommit_WithoutTransaction_RunsImmediately() {
        AtomicInteger calls = new AtomicInteger();

        TransactionCallbacks.runAfterCommit(calls::incrementAndGet);

        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("В активній транзакції дія відкладається до коміту")
    void runAfterCommit_InTransaction_RunsOnlyAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();
        AtomicInteger calls = new AtomicInteger();

        TransactionCallbacks.runAfterCommit(calls::incrementAndGet);

        assertThat(calls).hasValue(0);
        assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(1);

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(calls).hasValue(1);
    }

    @Test
    @DisplayName("При відкаті транзакції дія не виконується")
    void runAfterCommit_InTransaction_NotRunOnRollback() {
        TransactionSynchronizationManager.initSynchronization();
        AtomicInteger calls = new AtomicInteger();

        TransactionCallbacks.runAfterCommit(calls::incrementAndGet);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        assertThat(calls).hasValue(0);
    }
}
