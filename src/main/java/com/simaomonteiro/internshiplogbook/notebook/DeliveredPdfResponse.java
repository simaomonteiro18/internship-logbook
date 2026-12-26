package com.simaomonteiro.internshiplogbook.notebook;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

// a mesma descarga para o estagiario e para o professor
final class DeliveredPdfResponse {

    private DeliveredPdfResponse() {
    }

    static ResponseEntity<byte[]> of(long internshipId, int version, byte[] pdf) {
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename("caderno-%d-v%d.pdf".formatted(internshipId, version))
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(pdf);
    }
}
