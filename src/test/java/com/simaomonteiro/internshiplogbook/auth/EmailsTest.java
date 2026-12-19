package com.simaomonteiro.internshiplogbook.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;

class EmailsTest {

    @Test
    void trimsAndLowercases() {
        assertThat(Emails.normalize("  Ana@Escola.PT ")).isEqualTo("ana@escola.pt");
    }

    @Test
    void ignoresDefaultLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("tr"));
        try {
            assertThat(Emails.normalize("INES@ESCOLA.PT")).isEqualTo("ines@escola.pt");
        } finally {
            Locale.setDefault(previous);
        }
    }
}
