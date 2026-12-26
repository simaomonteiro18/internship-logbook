package com.simaomonteiro.internshiplogbook.notebook;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

// gerar um PDF gasta CPU e memoria; no pico do fim do estagio, o limite protege os outros pedidos (decisao 6)
@Component
@EnableConfigurationProperties(NotebookPdfProperties.class)
class PdfBulkhead {

    private final Semaphore slots;
    private final Duration acquireTimeout;

    PdfBulkhead(NotebookPdfProperties properties) {
        // fair: quem espera ha mais tempo e o primeiro a entrar
        this.slots = new Semaphore(properties.maxConcurrent(), true);
        this.acquireTimeout = properties.acquireTimeout();
    }

    <T> T call(Supplier<T> generation) {
        if (!acquire()) {
            throw new PdfCapacityException();
        }
        try {
            return generation.get();
        } finally {
            slots.release();
        }
    }

    private boolean acquire() {
        try {
            return slots.tryAcquire(acquireTimeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
