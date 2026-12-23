package com.simaomonteiro.internshiplogbook.auth;

import static com.simaomonteiro.internshiplogbook.auth.OpaqueTokens.newToken;
import static com.simaomonteiro.internshiplogbook.auth.OpaqueTokens.sha256Hex;

import com.simaomonteiro.internshiplogbook.company.CompanyTutor;
import com.simaomonteiro.internshiplogbook.crosstenant.TutorLinkLookup;
import com.simaomonteiro.internshiplogbook.crosstenant.TutorLinkLookup.FoundTutorLink;
import com.simaomonteiro.internshiplogbook.outbox.Outbox;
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
    private final Outbox outbox;
    private final AccessTokenIssuer accessTokenIssuer;
    private final Clock clock;
    private final TransactionTemplate transaction;

    TutorLinkService(TutorLinkLookup lookup, TutorLinkStore store, Outbox outbox, AccessTokenIssuer accessTokenIssuer,
                     Clock clock, DataSource dataSource) {
        this.lookup = lookup;
        this.store = store;
        this.outbox = outbox;
        this.accessTokenIssuer = accessTokenIssuer;
        this.clock = clock;
        // transacao JDBC e nao JPA: o new-link chega sem JWT, e abrir uma sessao do Hibernate sem escola falha
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    // so o job do outbox chama isto, fora de uma transacao: quando devolve, o link ja tem commit e pode ser enviado.
    // O tenant_id vem da entidade, lida com a escola na sessao, e nunca de um pedido
    public IssuedTutorLink issue(CompanyTutor tutor) {
        IssuedTutorLink link = transaction.execute(status -> {
            store.lockTutor(tutor.getTenantId(), tutor.getId());
            Instant now = clock.instant();
            Instant expiresAt = now.plus(LINK_TTL);
            String token = newToken();
            store.revokeActive(tutor.getTenantId(), tutor.getId(), now);
            long linkId = store.insert(tutor.getTenantId(), tutor.getId(), sha256Hex(token), expiresAt, now);
            return new IssuedTutorLink(tutor.getTenantId(), tutor.getId(), linkId, tutor.getEmail(), token, expiresAt);
        });
        log.info("Link emitido para o tutor {}: link {}, valido ate {}", link.tutorId(), link.linkId(), link.expiresAt());
        return link;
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

    // grava so o pedido no outbox: o link e criado quando o email sai, e vai para o email guardado do tutor, nunca
    // para quem fez o pedido (decisao 4)
    void requestNewLink(String token) {
        transaction.executeWithoutResult(status -> {
            Optional<FoundTutorLink> found = lookup.findByTokenHash(sha256Hex(token));
            if (found.isEmpty()) {
                return;
            }
            FoundTutorLink link = found.get();
            // bloqueia o tutor: dois pedidos em simultaneo nao gravam duas linhas
            store.lockTutor(link.tenantId(), link.tutorId());
            Instant limit = clock.instant().minus(NEW_LINK_COOLDOWN);
            if (outbox.tutorLinkRequestedSince(link.tenantId(), link.tutorId(), limit)) {
                log.info("Pedido de link novo ignorado: o tutor {} tem um link pendente ou pedido ha menos de {} minutos",
                        link.tutorId(), NEW_LINK_COOLDOWN.toMinutes());
                return;
            }
            outbox.tutorLink(link.tenantId(), link.tutorId());
            log.info("Pedido de link novo do tutor {} gravado no outbox", link.tutorId());
        });
    }
}
