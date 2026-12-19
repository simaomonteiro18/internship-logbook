package com.simaomonteiro.internshiplogbook.auth;

import java.util.Locale;
import java.util.Objects;

public final class Emails {

    private Emails() {
    }

    // Locale.ROOT porque com o locale por omissao em turco, "I" passaria a "ı" e o email deixava de bater certo
    public static String normalize(String email) {
        return Objects.requireNonNull(email, "email").trim().toLowerCase(Locale.ROOT);
    }
}
