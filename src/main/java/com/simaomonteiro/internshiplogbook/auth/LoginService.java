package com.simaomonteiro.internshiplogbook.auth;

import com.simaomonteiro.internshiplogbook.auth.CredentialsLookup.Credentials;
import com.simaomonteiro.internshiplogbook.security.TokenClaims;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
class LoginService {

    static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(15);

    private final CredentialsLookup credentialsLookup;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final String unknownEmailHash;

    LoginService(CredentialsLookup credentialsLookup, PasswordEncoder passwordEncoder, JwtEncoder jwtEncoder) {
        this.credentialsLookup = credentialsLookup;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.unknownEmailHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    LoginResponse login(Role role, String email, String password) {
        Optional<Credentials> credentials = credentialsLookup.findByEmail(role, Emails.normalize(email));

        // compara sempre com um hash BCrypt, mesmo com email desconhecido, para o tempo de resposta nao revelar que emails existem
        String hash = credentials.map(Credentials::passwordHash).orElse(unknownEmailHash);
        boolean passwordMatches = passwordEncoder.matches(password, hash);

        if (credentials.isEmpty() || !passwordMatches) {
            throw new InvalidCredentialsException();
        }
        return issueAccessToken(role, credentials.get());
    }

    private LoginResponse issueAccessToken(Role role, Credentials credentials) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(String.valueOf(credentials.id()))
                .issuedAt(now)
                .expiresAt(now.plus(ACCESS_TOKEN_TTL))
                .claim(TokenClaims.ROLE, role.name())
                .claim(TokenClaims.TENANT_ID, credentials.tenantId())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new LoginResponse(token, ACCESS_TOKEN_TTL.toSeconds());
    }
}
