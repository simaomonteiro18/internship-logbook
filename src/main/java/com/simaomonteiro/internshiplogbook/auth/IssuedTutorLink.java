package com.simaomonteiro.internshiplogbook.auth;

import java.time.Instant;

// o que a entrega precisa para mandar o link ao tutor; o token e o unico sitio onde o link existe em claro
public record IssuedTutorLink(long tenantId, long tutorId, long linkId, String email, String token, Instant expiresAt) {

    @Override
    public String toString() {
        return "IssuedTutorLink[tenantId=" + tenantId + ", tutorId=" + tutorId + ", linkId=" + linkId
                + ", email=" + email + ", token=***, expiresAt=" + expiresAt + "]";
    }
}
