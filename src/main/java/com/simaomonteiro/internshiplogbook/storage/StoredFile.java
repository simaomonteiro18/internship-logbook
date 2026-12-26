package com.simaomonteiro.internshiplogbook.storage;

import java.time.Instant;

// a hora e a do S3, e nao a do Clock da aplicacao
public record StoredFile(String key, Instant lastModified) {
}
