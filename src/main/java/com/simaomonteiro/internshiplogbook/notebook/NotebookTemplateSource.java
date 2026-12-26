package com.simaomonteiro.internshiplogbook.notebook;

// de onde vem o HTML do caderno; no passo 6.3 entra a implementacao que o vai buscar ao S3 (decisao 6)
public interface NotebookTemplateSource {

    NotebookTemplate load();
}
