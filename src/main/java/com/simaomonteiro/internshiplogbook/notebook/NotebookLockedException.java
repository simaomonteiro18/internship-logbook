package com.simaomonteiro.internshiplogbook.notebook;

public class NotebookLockedException extends RuntimeException {

    NotebookLockedException() {
        super("O caderno foi entregue. Pede ao professor acompanhante para o reabrir.");
    }
}
