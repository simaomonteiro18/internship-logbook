package com.simaomonteiro.internshiplogbook.notebook;

import java.nio.charset.StandardCharsets;

// s3Key e null no template do jar
public record NotebookTemplate(String content, String s3Key) {

    // o hash do conteudo, e nao um numero escrito a mao: um ficheiro substituido na mesma chave da outra versao (decisao 6)
    public String version() {
        return Sha256.hex(content.getBytes(StandardCharsets.UTF_8));
    }
}
