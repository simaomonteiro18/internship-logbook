package com.simaomonteiro.internshiplogbook.notebook;

class NotebookNotDeliveredException extends RuntimeException {

    NotebookNotDeliveredException() {
        super("O caderno não está entregue, por isso não há nada para reabrir.");
    }
}
