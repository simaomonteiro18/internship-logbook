package com.simaomonteiro.internshiplogbook.notebook;

import com.simaomonteiro.internshiplogbook.school.SchoolRepository;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorage;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorageException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// o template da escola, lido do S3 em cada PDF, ou o do jar se a escola nao tiver chave. Uma falha nunca cai para o do
// jar: um caderno entregue com o template errado e imutavel, e um 503 corrige-se e repete-se (decisao 6)
@Component
class SchoolNotebookTemplateSource implements NotebookTemplateSource {

    private static final Logger log = LoggerFactory.getLogger(SchoolNotebookTemplateSource.class);

    // lido no arranque: um jar sem o template nao arranca, em vez de falhar no primeiro caderno
    private final NotebookTemplateSource jar = new ClasspathNotebookTemplateSource();
    private final SchoolRepository schools;
    private final NotebookStorage storage;

    SchoolNotebookTemplateSource(SchoolRepository schools, NotebookStorage storage) {
        this.schools = schools;
        this.storage = storage;
    }

    // a consulta da chave tem a sua transacao curta, que fecha antes da leitura do S3
    @Override
    public NotebookTemplate load(long schoolId) {
        String key = schools.findById(schoolId).orElseThrow().getPdfTemplateKey();
        return key == null ? jar.load(schoolId) : new NotebookTemplate(read(schoolId, key), key);
    }

    private String read(long schoolId, String key) {
        Optional<byte[]> file;
        try {
            file = storage.get(key);
        } catch (NotebookStorageException e) {
            log.error("Leitura do template da escola {} falhou: {}", schoolId, key, e);
            throw NotebookUnavailableException.onTemplate(e);
        }
        if (file.isEmpty()) {
            log.error("O template da escola {} nao existe no S3: {}", schoolId, key);
            throw NotebookUnavailableException.onTemplate(null);
        }
        try {
            // new String() trocava os bytes invalidos por outro caracter, sem erro: o PDF saia com os acentos
            // estragados e o hash nao era o do ficheiro
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.get())).toString();
        } catch (CharacterCodingException e) {
            log.error("O template da escola {} nao esta em UTF-8: {}", schoolId, key, e);
            throw NotebookUnavailableException.onTemplate(e);
        }
    }
}
