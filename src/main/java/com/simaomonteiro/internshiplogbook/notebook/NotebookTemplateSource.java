package com.simaomonteiro.internshiplogbook.notebook;

// de onde vem o HTML do caderno de cada escola (decisao 6)
public interface NotebookTemplateSource {

    NotebookTemplate load(long schoolId);
}
