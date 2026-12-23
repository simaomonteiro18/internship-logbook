package com.simaomonteiro.internshiplogbook.tenant;

import com.simaomonteiro.internshiplogbook.security.TokenClaims;
import java.util.Map;
import java.util.Optional;
import org.hibernate.cfg.MultiTenancySettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
class JwtTenantIdentifierResolver implements CurrentTenantIdentifierResolver<Long>, HibernatePropertiesCustomizer {

    @Override
    public Long resolveCurrentTenantIdentifier() {
        Optional<Long> jobTenant = TenantScope.current();
        if (jobTenant.isPresent()) {
            return jobTenant.get();
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token
                && token.getToken().getClaim(TokenClaims.TENANT_ID) instanceof Number tenantId) {
            return tenantId.longValue();
        }
        // falhar em vez de devolver null garante que um acesso sem escola nunca le dados de todas as escolas
        throw new MissingTenantException();
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }

    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        hibernateProperties.put(MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, this);
    }
}
