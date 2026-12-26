package com.simaomonteiro.internshiplogbook.jobs;

import com.simaomonteiro.internshiplogbook.crosstenant.NotebookFileLookup;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorage;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorageException;
import com.simaomonteiro.internshiplogbook.storage.StoredFile;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// apaga do S3 os cadernos cuja entrega nao chegou a ser gravada (decisao 9). So ve o prefixo schools/: os templates
// das escolas estao em templates/ e nunca se apagam (decisao 6)
@Component
public class OrphanNotebooksJob {

    public static final long LOCK_KEY = 5_100_003L;
    static final String PREFIX = "schools/";
    // uma entrega grava a linha logo a seguir ao upload: sem margem, o job podia apagar o ficheiro de uma entrega cujo
    // commit ainda esta a decorrer
    static final Duration MIN_AGE = Duration.ofHours(24);

    private static final Logger log = LoggerFactory.getLogger(OrphanNotebooksJob.class);

    private final AdvisoryLock lock;
    private final NotebookStorage storage;
    private final NotebookFileLookup files;
    private final Clock clock;
    private final int maxPerRun;

    OrphanNotebooksJob(AdvisoryLock lock, NotebookStorage storage, NotebookFileLookup files, Clock clock,
                       @Value("${notebook.orphans.max-per-run}") int maxPerRun) {
        this.lock = lock;
        this.storage = storage;
        this.files = files;
        this.clock = clock;
        this.maxPerRun = maxPerRun;
    }

    @Scheduled(cron = "${notebook.orphans.cron}", zone = "Europe/Lisbon")
    void scheduled() {
        deleteOrphans();
    }

    // devolve false quando outra instancia ja esta a correr o job
    public boolean deleteOrphans() {
        boolean ran = lock.runExclusively(LOCK_KEY, this::deleteUnlessTooMany);
        if (!ran) {
            log.info("Ficheiros orfaos nao procurados: outra instancia tem o lock {}", LOCK_KEY);
        }
        return ran;
    }

    // a listagem vem antes da consulta: uma linha gravada entre as duas ja e encontrada
    private void deleteUnlessTooMany() {
        Instant limit = clock.instant().minus(MIN_AGE);
        List<String> candidates = storage.list(PREFIX).stream()
                .filter(file -> file.lastModified().isBefore(limit))
                .map(StoredFile::key)
                .toList();
        Set<String> recorded = files.findRecorded(candidates);
        List<String> orphans = candidates.stream().filter(key -> !recorded.contains(key)).toList();
        if (orphans.size() > maxPerRun) {
            log.error("{} ficheiros orfaos no S3, mais do que o limite de {}: nenhum foi apagado. Um numero assim "
                    + "indica um erro do job, e nao orfaos reais", orphans.size(), maxPerRun);
            return;
        }
        delete(orphans);
    }

    // um ficheiro que falhe nao para os outros, e as chaves apagadas ficam sempre no log; o que falhou volta a ser
    // encontrado na noite seguinte
    private void delete(List<String> orphans) {
        List<String> deleted = new ArrayList<>();
        for (String key : orphans) {
            try {
                storage.delete(key);
                deleted.add(key);
            } catch (NotebookStorageException e) {
                log.error("O ficheiro orfao {} nao foi apagado", key, e);
            }
        }
        log.info("Ficheiros orfaos apagados do S3: {} {}", deleted.size(), deleted);
    }
}
