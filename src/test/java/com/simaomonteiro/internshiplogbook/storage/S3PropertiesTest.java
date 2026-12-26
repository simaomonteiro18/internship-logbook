package com.simaomonteiro.internshiplogbook.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class S3PropertiesTest {

    @Test
    void refusesMissingCredentials() {
        assertThatThrownBy(() -> new S3Properties("", "eu-west-1", "cadernos", false, "", "segredo"))
                .hasMessage("S3_ACCESS_KEY em falta");
        assertThatThrownBy(() -> new S3Properties("", "eu-west-1", "cadernos", false, "chave", null))
                .hasMessage("S3_SECRET_KEY em falta");
    }

    @Test
    void toStringDoesNotShowTheCredentials() {
        S3Properties properties = new S3Properties("", "eu-west-1", "cadernos", false, "a-chave", "o-segredo");

        assertThat(properties.toString()).contains("cadernos").doesNotContain("a-chave", "o-segredo");
    }
}
