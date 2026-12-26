package com.simaomonteiro.internshiplogbook.notebook;

// o ficheiro do S3 desapareceu ou ja nao tem o hash guardado na entrega
class NotebookCorruptedException extends RuntimeException {

    NotebookCorruptedException() {
        super("O ficheiro guardado não corresponde ao caderno entregue.");
    }
}
