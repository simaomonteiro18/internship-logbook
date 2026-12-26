package com.simaomonteiro.internshiplogbook.notebook;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("notebook.pdf")
public record NotebookPdfProperties(int maxConcurrent, Duration acquireTimeout) {

    public NotebookPdfProperties {
        // com zero vagas a aplicacao arrancava e todos os cadernos davam 503
        if (maxConcurrent < 1) {
            throw new IllegalStateException("notebook.pdf.max-concurrent tem de ser pelo menos 1");
        }
        if (acquireTimeout == null || acquireTimeout.isNegative()) {
            throw new IllegalStateException("notebook.pdf.acquire-timeout em falta ou negativo");
        }
    }
}
