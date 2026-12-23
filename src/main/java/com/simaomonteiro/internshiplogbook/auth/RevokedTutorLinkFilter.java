package com.simaomonteiro.internshiplogbook.auth;

import com.simaomonteiro.internshiplogbook.security.TokenClaims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.filter.OncePerRequestFilter;

// corre depois da validacao do JWT. O JWT do tutor so se revoga por aqui: sem esta consulta, um link revogado
// continuava a servir ate a sessao expirar (decisao 4). Nao e um @Component, para nao ser registado duas vezes
public class RevokedTutorLinkFilter extends OncePerRequestFilter {

    private final TutorLinkService tutorLinkService;
    private final AuthenticationEntryPoint entryPoint = new BearerTokenAuthenticationEntryPoint();

    public RevokedTutorLinkFilter(TutorLinkService tutorLinkService) {
        this.tutorLinkService = tutorLinkService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token && isTutor(token.getToken())
                && linkRevoked(token.getToken())) {
            SecurityContextHolder.clearContext();
            entryPoint.commence(request, response, new InvalidBearerTokenException("Link do tutor revogado"));
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean isTutor(Jwt jwt) {
        return Role.TUTOR.name().equals(jwt.getClaimAsString(TokenClaims.ROLE));
    }

    private boolean linkRevoked(Jwt jwt) {
        if (!(jwt.getClaim(TokenClaims.TENANT_ID) instanceof Number tenantId)
                || !(jwt.getClaim(TokenClaims.LINK_ID) instanceof Number linkId)) {
            return true;
        }
        return tutorLinkService.isRevoked(tenantId.longValue(), linkId.longValue());
    }
}
