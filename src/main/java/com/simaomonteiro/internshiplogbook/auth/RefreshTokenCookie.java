package com.simaomonteiro.internshiplogbook.auth;

import java.time.Duration;
import org.springframework.http.ResponseCookie;

final class RefreshTokenCookie {

    static final String NAME = "refresh_token";
    private static final String PATH = "/api/auth";

    private RefreshTokenCookie() {
    }

    static ResponseCookie of(IssuedRefreshToken token) {
        return builder(token.value(), token.validity()).build();
    }

    // o browser so apaga o cookie se o nome, o Path e os outros atributos baterem com os do cookie criado
    static ResponseCookie cleared() {
        return builder("", Duration.ZERO).build();
    }

    private static ResponseCookie.ResponseCookieBuilder builder(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path(PATH)
                .maxAge(maxAge);
    }
}
