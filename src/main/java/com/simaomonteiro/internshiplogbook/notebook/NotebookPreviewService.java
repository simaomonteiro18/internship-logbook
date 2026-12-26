package com.simaomonteiro.internshiplogbook.notebook;

import org.springframework.stereotype.Service;

// sem @Transactional de proposito: a transacao e so a do reader, e a espera por vaga e a geracao correm sem ligacao
// a base de dados. Um @Transactional aqui prendia uma ligacao do pool por cada PDF
@Service
public class NotebookPreviewService {

    private final NotebookContentReader reader;
    private final PdfBulkhead bulkhead;
    private final NotebookPdfGenerator generator;

    NotebookPreviewService(NotebookContentReader reader, PdfBulkhead bulkhead, NotebookPdfGenerator generator) {
        this.reader = reader;
        this.bulkhead = bulkhead;
        this.generator = generator;
    }

    public byte[] preview(long internId, long internshipId) {
        NotebookContent notebook = reader.read(internId, internshipId);
        return bulkhead.call(() -> generator.generate(notebook, true)).bytes();
    }
}
