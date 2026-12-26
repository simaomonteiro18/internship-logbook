package com.simaomonteiro.internshiplogbook.notebook;

class NotebookChangedException extends RuntimeException {

    NotebookChangedException() {
        super("O caderno mudou enquanto estava a ser gerado. Tenta outra vez.");
    }
}
