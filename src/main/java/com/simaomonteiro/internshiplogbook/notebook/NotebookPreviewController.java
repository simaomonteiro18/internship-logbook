package com.simaomonteiro.internshiplogbook.notebook;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class NotebookPreviewController {

    private final NotebookPreviewService service;

    NotebookPreviewController(NotebookPreviewService service) {
        this.service = service;
    }

    // o estagiario e sempre o do JWT, nunca um id que venha no pedido
    @GetMapping("/api/internships/{internshipId}/notebook/preview")
    ResponseEntity<byte[]> preview(@AuthenticationPrincipal Jwt jwt, @PathVariable long internshipId) {
        byte[] pdf = service.preview(Long.parseLong(jwt.getSubject()), internshipId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().build().toString())
                .cacheControl(CacheControl.noStore())
                .body(pdf);
    }
}
