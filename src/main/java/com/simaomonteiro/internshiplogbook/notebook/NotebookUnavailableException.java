package com.simaomonteiro.internshiplogbook.notebook;

// o S3 nao respondeu ou recusou o pedido, ou o template da escola nao se consegue usar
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

    static NotebookUnavailableException onTemplate(Throwable cause) {
        return new NotebookUnavailableException(
                "Não foi possível carregar o modelo do caderno da tua escola. Tenta mais tarde.", cause);
    }
}
