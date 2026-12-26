package com.simaomonteiro.internshiplogbook.notebook;

import com.simaomonteiro.internshiplogbook.notebook.NotebookContent.Missing;

// ainda nao se pode entregar: falta alguma coisa, ou o estagio ainda nao chegou ao ultimo dia
class NotebookNotReadyException extends RuntimeException {

    private final transient Missing missing;

    NotebookNotReadyException(String message, Missing missing) {
        super(message);
        this.missing = missing;
    }

    Missing getMissing() {
        return missing;
    }
}
