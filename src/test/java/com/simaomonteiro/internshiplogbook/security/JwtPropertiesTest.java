package com.simaomonteiro.internshiplogbook.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class JwtPropertiesTest {

    @Test
    void acceptsSecretWith32Bytes() {
        assertThat(new JwtProperties("a".repeat(32)).secretKey().getEncoded()).hasSize(32);
    }

    @Test
    void rejectsSecretWith31Bytes() {
        assertThatThrownBy(() -> new JwtProperties("a".repeat(31)))
                .hasMessage("JWT_SECRET tem de ter pelo menos 32 bytes");
    }

    @Test
    void countsBytesNotCharacters() {
        // "ç" ocupa 2 bytes em UTF-8: 16 caracteres, 32 bytes
        assertThat(new JwtProperties("ç".repeat(16)).secretKey().getEncoded()).hasSize(32);
    }

    @Test
    void rejectsMissingSecret() {
        assertThatThrownBy(() -> new JwtProperties(null)).hasMessage("JWT_SECRET em falta");
        assertThatThrownBy(() -> new JwtProperties("  ")).hasMessage("JWT_SECRET em falta");
    }

    @Test
    void doesNotPrintSecret() {
        assertThat(new JwtProperties("a".repeat(32)).toString()).doesNotContain("aaaa");
    }
}
