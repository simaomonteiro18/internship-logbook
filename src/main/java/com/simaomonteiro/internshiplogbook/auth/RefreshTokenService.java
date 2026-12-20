package com.simaomonteiro.internshiplogbook.auth;

import com.simaomonteiro.internshiplogbook.auth.RefreshTokenStore.StoredRefreshToken;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class RefreshTokenService {

    static final Duration IDLE_TTL = Duration.ofDays(7);
    static final Duration SESSION_TTL = Duration.ofDays(30);
    private static final int TOKEN_BYTES = 32;

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

    private final RefreshTokenStore store;
    private final AccessTokenIssuer accessTokenIssuer;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final SecureRandom random = new SecureRandom();

    RefreshTokenService(RefreshTokenStore store, AccessTokenIssuer accessTokenIssuer, Clock clock, DataSource dataSource) {
        this.store = store;
        this.accessTokenIssuer = accessTokenIssuer;
        this.clock = clock;
        // transacao JDBC e nao JPA: abrir uma sessao do Hibernate sem JWT lanca MissingTenantException
        this.transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    IssuedRefreshToken startSession(Role role, long userId, long tenantId) {
        Instant now = clock.instant();
        return issue(role, userId, tenantId, now, now);
    }

    // vazio quando o token nao serve; o controller responde 401
    Optional<IssuedSession> rotate(String token) {
        return transaction.execute(status -> rotateInTransaction(sha256Hex(token)));
    }

    void revoke(String token) {
        store.revokeByHash(sha256Hex(token), clock.instant());
    }

    private Optional<IssuedSession> rotateInTransaction(String tokenHash) {
        Instant now = clock.instant();
        Optional<StoredRefreshToken> found = store.findByHashForUpdate(tokenHash);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        StoredRefreshToken stored = found.get();
        if (stored.revokedAt() != null || !now.isBefore(stored.expiresAt())) {
            return Optional.empty();
        }
        if (stored.usedAt() != null) {
            // nao se sabe se quem reapresenta o token e o utilizador ou quem o copiou, por isso corta-se a sessao aos dois
            store.revokeAllOf(stored.userId(), stored.role(), now);
            log.warn("Refresh token reutilizado: revogados os refresh tokens do utilizador {} {}", stored.role(), stored.userId());
            return Optional.empty();
        }
        store.markUsed(stored.id(), now);
        IssuedRefreshToken next = issue(stored.role(), stored.userId(), stored.tenantId(), stored.sessionStartedAt(), now);
        LoginResponse accessToken = accessTokenIssuer.issue(stored.role(), stored.userId(), stored.tenantId());
        return Optional.of(new IssuedSession(accessToken, next));
    }

    private IssuedRefreshToken issue(Role role, long userId, long tenantId, Instant sessionStartedAt, Instant now) {
        Instant idleLimit = now.plus(IDLE_TTL);
        Instant sessionLimit = sessionStartedAt.plus(SESSION_TTL);
        Instant expiresAt = idleLimit.isBefore(sessionLimit) ? idleLimit : sessionLimit;

        String token = newToken();
        store.insert(sha256Hex(token), tenantId, userId, role, sessionStartedAt, expiresAt, now);
        return new IssuedRefreshToken(token, Duration.between(now, expiresAt));
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256Hex(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
