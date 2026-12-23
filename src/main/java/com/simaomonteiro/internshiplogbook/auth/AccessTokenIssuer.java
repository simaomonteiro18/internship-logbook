package com.simaomonteiro.internshiplogbook.auth;

import com.simaomonteiro.internshiplogbook.security.TokenClaims;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
class AccessTokenIssuer {

    static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(15);
    static final Duration TUTOR_SESSION_TTL = Duration.ofMinutes(30);

    private final JwtEncoder jwtEncoder;
    private final Clock clock;

    AccessTokenIssuer(JwtEncoder jwtEncoder, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.clock = clock;
    }

    LoginResponse issue(Role role, long userId, long tenantId) {
        return encode(claims(role, userId, tenantId, ACCESS_TOKEN_TTL).build(), ACCESS_TOKEN_TTL);
    }

    // o link_id deixa cada pedido do tutor confirmar que o link nao foi revogado entretanto
    LoginResponse issueTutor(long tutorId, long tenantId, long linkId) {
        JwtClaimsSet claims = claims(Role.TUTOR, tutorId, tenantId, TUTOR_SESSION_TTL)
                .claim(TokenClaims.LINK_ID, linkId)
                .build();
        return encode(claims, TUTOR_SESSION_TTL);
    }

    private JwtClaimsSet.Builder claims(Role role, long userId, long tenantId, Duration ttl) {
        Instant now = clock.instant();
        return JwtClaimsSet.builder()
                .subject(String.valueOf(userId))
                .issuedAt(now)
                .expiresAt(now.plus(ttl))
                .claim(TokenClaims.ROLE, role.name())
                .claim(TokenClaims.TENANT_ID, tenantId);
    }

    private LoginResponse encode(JwtClaimsSet claims, Duration ttl) {
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new LoginResponse(token, ttl.toSeconds());
    }
}
