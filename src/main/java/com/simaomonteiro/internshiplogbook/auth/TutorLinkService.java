package com.simaomonteiro.internshiplogbook.auth;

import static com.simaomonteiro.internshiplogbook.auth.OpaqueTokens.newToken;
import static com.simaomonteiro.internshiplogbook.auth.OpaqueTokens.sha256Hex;

import com.simaomonteiro.internshiplogbook.company.CompanyTutor;
import com.simaomonteiro.internshiplogbook.crosstenant.TutorLinkLookup;
import com.simaomonteiro.internshiplogbook.crosstenant.TutorLinkLookup.FoundTutorLink;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

// o token do link nunca vai para o log: so o id do tutor e o id do link
@Service
public class TutorLinkService {

    static final Duration LINK_TTL = Duration.ofDays(7);
    static final Duration NEW_LINK_COOLDOWN = Duration.ofMinutes(15);

    private static final Logger log = LoggerFactory.getLogger(TutorLinkService.class);

    private final TutorLinkLookup lookup;
    private final TutorLinkStore store;
    private final TutorLinkDelivery delivery;
    private final AccessTokenIssuer accessTokenIssuer;
    private final Clock clock;
    private final TransactionTemplate transaction;

    TutorLinkService(TutorLinkLookup lookup, TutorLinkStore store, TutorLinkDelivery delivery,
                     AccessTokenIssuer accessTokenIssuer, Clock clock, DataSource dataSource) {
        this.lookup = lookup;
        this.store = store;
        this.delivery = delivery;
        this.accessTokenIssuer = accessTokenIssuer;
        this.clock = clock;
        // transacao JDBC e nao JPA: o new-link chega sem JWT, e abrir uma sessao do Hibernate sem escola falha
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    // o tenant_id e o email vem da entidade, lida com a escola na sessao, e nunca de um pedido
    public void issue(CompanyTutor tutor) {
        transaction.executeWithoutResult(status -> {
            store.lockTutor(tutor.getTenantId(), tutor.getId());
            issueLocked(tutor.getTenantId(), tutor.getId(), tutor.getEmail());
        });
    }

    public boolean isRevoked(long tenantId, long linkId) {
        return store.isRevoked(tenantId, linkId);
    }

    // vazio quando o link nao serve; o controller responde 401 sem dizer porque
    Optional<LoginResponse> openSession(String token) {
        Instant now = clock.instant();
        return lookup.findByTokenHash(sha256Hex(token))
                .filter(link -> link.isUsableAt(now))
                .map(link -> accessTokenIssuer.issueTutor(link.tutorId(), link.tenantId(), link.id()));
    }

    // o link novo vai para o email guardado do tutor, nunca para quem fez o pedido (decisao 4)
    void requestNewLink(String token) {
        transaction.executeWithoutResult(status -> {
            Optional<FoundTutorLink> found = lookup.findByTokenHash(sha256Hex(token));
            if (found.isEmpty()) {
                return;
            }
            FoundTutorLink link = found.get();
            store.lockTutor(link.tenantId(), link.tutorId());
            if (issuedRecently(link.tenantId(), link.tutorId())) {
                log.info("Pedido de link novo ignorado: o tutor {} recebeu um link ha menos de {} minutos",
                        link.tutorId(), NEW_LINK_COOLDOWN.toMinutes());
                return;
            }
            issueLocked(link.tenantId(), link.tutorId(), link.tutorEmail());
        });
    }

    // conta qualquer link criado, pedido pelo tutor ou mandado pelo lembrete: em ambos os casos ja tem um link recente
    private boolean issuedRecently(long tenantId, long tutorId) {
        Instant limit = clock.instant().minus(NEW_LINK_COOLDOWN);
        return store.lastCreatedAt(tenantId, tutorId)
                .filter(createdAt -> createdAt.isAfter(limit))
                .isPresent();
    }

    private void issueLocked(long tenantId, long tutorId, String email) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(LINK_TTL);
        String token = newToken();

        store.revokeActive(tenantId, tutorId, now);
        long linkId = store.insert(tenantId, tutorId, sha256Hex(token), expiresAt, now);
        delivery.deliver(new IssuedTutorLink(tenantId, tutorId, linkId, email, token, expiresAt));
        log.info("Link emitido para o tutor {}: link {}, valido ate {}", tutorId, linkId, expiresAt);
    }
}
