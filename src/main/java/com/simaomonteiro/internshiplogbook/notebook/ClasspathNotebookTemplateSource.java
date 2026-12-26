package com.simaomonteiro.internshiplogbook.notebook;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class ClasspathNotebookTemplateSource implements NotebookTemplateSource {

    static final String PATH = "notebook/default-template.html";
    static final String VERSION = "default-v1";

    // lido no arranque: um jar sem o template nao arranca, em vez de falhar no primeiro caderno
    private final NotebookTemplate template;

    public ClasspathNotebookTemplateSource() {
        try {
            this.template = new NotebookTemplate(
                    new ClassPathResource(PATH).getContentAsString(StandardCharsets.UTF_8), VERSION);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public NotebookTemplate load() {
        return template;
    }
}
