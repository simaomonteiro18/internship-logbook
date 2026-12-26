package com.simaomonteiro.internshiplogbook.notebook;

class PdfCapacityException extends RuntimeException {

    PdfCapacityException() {
        super("O servidor está ocupado a gerar cadernos. Tenta outra vez dentro de alguns segundos.");
    }
}
