package com.simaomonteiro.internshiplogbook.notebook;

class NotebookDeliveryNotFoundException extends RuntimeException {

    NotebookDeliveryNotFoundException() {
        super("Versão do caderno não encontrada.");
    }
}
