package com.simaomonteiro.internshiplogbook.notebook;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;

// o template do jar, igual para todas as escolas. Nao e um bean: quem decide se a escola o usa e o
// SchoolNotebookTemplateSource
public class ClasspathNotebookTemplateSource implements NotebookTemplateSource {

    static final String PATH = "notebook/default-template.html";

    private final NotebookTemplate template;

    public ClasspathNotebookTemplateSource() {
        try {
            this.template = new NotebookTemplate(
                    new ClassPathResource(PATH).getContentAsString(StandardCharsets.UTF_8), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public NotebookTemplate load(long schoolId) {
        return template;
    }
}
