package com.simaomonteiro.internshiplogbook.notebook;

public class NotebookLockedException extends RuntimeException {

    private NotebookLockedException(String message) {
        super(message);
    }

    static NotebookLockedException forIntern() {
        return new NotebookLockedException("O caderno foi entregue. Pede ao professor acompanhante para o reabrir.");
    }

    static NotebookLockedException forReversal() {
        return new NotebookLockedException("O caderno foi entregue. Contacta o professor acompanhante.");
    }
}
