package com.simaomonteiro.internshiplogbook.outbox;

import com.simaomonteiro.internshiplogbook.crosstenant.OutboxReservation;
import com.simaomonteiro.internshiplogbook.crosstenant.OutboxReservation.ReservedOutboxMessage;
import com.simaomonteiro.internshiplogbook.tenant.TenantScope;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// envia as linhas PENDING do outbox (decisao 5). Nao corre dentro de uma transacao: cada passo tem a sua, curta, e o
// email sai sem nenhuma aberta. O token do link do tutor so existe no email, nunca no log nem numa coluna
@Component
public class OutboxJob {

    static final int BATCH_SIZE = 50;
    static final Duration RESERVATION = Duration.ofMinutes(15);
    static final List<Duration> RETRY_DELAYS = List.of(
            Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6));
    // a primeira tentativa e uma nova depois de cada atraso
    static final int MAX_ATTEMPTS = RETRY_DELAYS.size() + 1;
    static final int MAX_ERROR_LENGTH = 1000;

    private static final Logger log = LoggerFactory.getLogger(OutboxJob.class);

    private final OutboxReservation reservation;
    private final OutboxEmails emails;
    private final EmailSender sender;
    private final OutboxStore store;
    private final Clock clock;

    OutboxJob(OutboxReservation reservation, OutboxEmails emails, EmailSender sender, OutboxStore store, Clock clock) {
        this.reservation = reservation;
        this.emails = emails;
        this.sender = sender;
        this.store = store;
        this.clock = clock;
    }

    @Scheduled(cron = "${outbox.cron}")
    void scheduled() {
        sendPending();
    }

    // devolve quantos emails sairam
    public int sendPending() {
        Instant now = clock.instant();
        List<ReservedOutboxMessage> reserved = reservation.reserve(BATCH_SIZE, now, now.plus(RESERVATION));
        int sent = 0;
        for (ReservedOutboxMessage message : reserved) {
            // uma linha que rebenta nao para as outras; a reserva expira e ela volta a ser tentada
            try {
                if (process(message)) {
                    sent++;
                }
            } catch (RuntimeException e) {
                log.error("Erro ao tratar a linha {} do outbox ({})", message.id(), message.type(), e);
            }
        }
        return sent;
    }

    private boolean process(ReservedOutboxMessage message) {
        try {
            OutgoingEmail email = TenantScope.call(message.tenantId(), () -> emails.compose(message));
            sender.send(email);
        } catch (RuntimeException e) {
            failed(message, e);
            return false;
        }
        store.markSent(message.tenantId(), message.id(), clock.instant());
        log.info("Email do outbox enviado: linha {} ({})", message.id(), message.type());
        return true;
    }

    private void failed(ReservedOutboxMessage message, RuntimeException e) {
        int attempts = message.attempts() + 1;
        String error = describe(e);
        if (attempts >= MAX_ATTEMPTS) {
            store.markFailed(message.tenantId(), message.id(), attempts, error);
            log.warn("Email do outbox passou a FAILED depois de {} tentativas: linha {} ({}), escola {}: {}",
                    attempts, message.id(), message.type(), message.tenantId(), error);
            return;
        }
        Instant next = clock.instant().plus(RETRY_DELAYS.get(attempts - 1));
        store.retryLater(message.tenantId(), message.id(), attempts, next, error);
        log.info("Falha no envio da linha {} do outbox ({}), tentativa {} de {}; a seguinte e a {}: {}",
                message.id(), message.type(), attempts, MAX_ATTEMPTS, next, error);
    }

    private static String describe(RuntimeException e) {
        String error = e.getClass().getSimpleName() + ": " + e.getMessage();
        return error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH);
    }
}
