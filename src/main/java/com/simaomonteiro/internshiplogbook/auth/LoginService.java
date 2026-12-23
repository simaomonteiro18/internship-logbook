package com.simaomonteiro.internshiplogbook.auth;

import com.simaomonteiro.internshiplogbook.crosstenant.CredentialsLookup;
import com.simaomonteiro.internshiplogbook.crosstenant.CredentialsLookup.Credentials;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
class LoginService {

    private final CredentialsLookup credentialsLookup;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer accessTokenIssuer;
    private final RefreshTokenService refreshTokenService;
    private final String unknownEmailHash;

    LoginService(CredentialsLookup credentialsLookup, PasswordEncoder passwordEncoder,
                 AccessTokenIssuer accessTokenIssuer, RefreshTokenService refreshTokenService) {
        this.credentialsLookup = credentialsLookup;
        this.passwordEncoder = passwordEncoder;
        this.accessTokenIssuer = accessTokenIssuer;
        this.refreshTokenService = refreshTokenService;
        this.unknownEmailHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    IssuedSession login(Role role, String email, String password) {
        Optional<Credentials> credentials = credentialsLookup.findByEmail(role, Emails.normalize(email));

        // compara sempre com um hash BCrypt, mesmo com email desconhecido, para o tempo de resposta nao revelar que emails existem
        String hash = credentials.map(Credentials::passwordHash).orElse(unknownEmailHash);
        boolean passwordMatches = passwordEncoder.matches(password, hash);

        if (credentials.isEmpty() || !passwordMatches) {
            throw new InvalidCredentialsException();
        }
        Credentials user = credentials.get();
        return new IssuedSession(
                accessTokenIssuer.issue(role, user.id(), user.tenantId()),
                refreshTokenService.startSession(role, user.id(), user.tenantId()));
    }
}
