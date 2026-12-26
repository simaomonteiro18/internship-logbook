package com.simaomonteiro.internshiplogbook.notebook;

// o S3 nao respondeu ou recusou o pedido
class NotebookUnavailableException extends RuntimeException {

    private NotebookUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    static NotebookUnavailableException onUpload(Throwable cause) {
        return new NotebookUnavailableException("Não foi possível guardar o caderno. Tenta outra vez.", cause);
    }

    static NotebookUnavailableException onDownload(Throwable cause) {
        return new NotebookUnavailableException("Não foi possível descarregar o caderno. Tenta outra vez.", cause);
    }
}
