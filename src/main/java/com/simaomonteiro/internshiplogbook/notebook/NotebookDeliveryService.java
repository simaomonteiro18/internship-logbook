package com.simaomonteiro.internshiplogbook.notebook;

import com.simaomonteiro.internshiplogbook.internship.Internship;
import com.simaomonteiro.internshiplogbook.internship.InternshipRepository;
import com.simaomonteiro.internshiplogbook.notebook.NotebookDeliveryRecorder.Deliverable;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorage;
import com.simaomonteiro.internshiplogbook.storage.NotebookStorageException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// sem @Transactional de proposito: o PDF, o upload e a descarga correm sem ligacao a base de dados (decisao 9). Cada
// leitura dos repositorios tem a sua transacao curta, e o @TenantId restringe-a a escola da sessao
@Service
public class NotebookDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(NotebookDeliveryService.class);

    private final NotebookDeliveryRecorder recorder;
    private final PdfBulkhead bulkhead;
    private final NotebookPdfGenerator generator;
    private final NotebookStorage storage;
    private final InternshipRepository internships;
    private final NotebookDeliveryRepository deliveries;

    NotebookDeliveryService(NotebookDeliveryRecorder recorder, PdfBulkhead bulkhead, NotebookPdfGenerator generator,
                            NotebookStorage storage, InternshipRepository internships,
                            NotebookDeliveryRepository deliveries) {
        this.recorder = recorder;
        this.bulkhead = bulkhead;
        this.generator = generator;
        this.storage = storage;
        this.internships = internships;
        this.deliveries = deliveries;
    }

    // primeiro o ficheiro, depois a linha: se algo falhar pelo meio, sobra um ficheiro que ninguem ve, e nunca uma
    // linha sem ficheiro (decisao 9)
    public NotebookDelivery deliver(long internId, long internshipId) {
        Deliverable deliverable = recorder.check(internId, internshipId);
        NotebookPdf pdf = bulkhead.call(() -> generator.generate(deliverable.content(), false));
        StoredNotebook file = upload(deliverable.tenantId(), internshipId, pdf);
        try {
            return recorder.record(internId, internshipId, deliverable.content(), file);
        } catch (RuntimeException e) {
            log.warn("Entrega do estagio {} nao gravada ({}): o ficheiro {} ficou orfao no S3",
                    internshipId, e.getClass().getSimpleName(), file.key());
            throw e;
        }
    }

    public List<NotebookDelivery> list(long internId, long internshipId) {
        return deliveries.findByInternshipIdOrderByVersionAsc(internshipOfIntern(internId, internshipId).getId());
    }

    public byte[] download(long internId, long internshipId, int version) {
        return download(internshipOfIntern(internId, internshipId), version);
    }

    // professor: so os estagios de que e o professor acompanhante, e nao todos os da escola
    public List<NotebookDelivery> listForSupervisor(long supervisorId, long internshipId) {
        return deliveries.findByInternshipIdOrderByVersionAsc(internshipOfSupervisor(supervisorId, internshipId).getId());
    }

    public byte[] downloadForSupervisor(long supervisorId, long internshipId, int version) {
        return download(internshipOfSupervisor(supervisorId, internshipId), version);
    }

    private StoredNotebook upload(long tenantId, long internshipId, NotebookPdf pdf) {
        String key = "schools/%d/internships/%d/%s.pdf".formatted(tenantId, internshipId, UUID.randomUUID());
        String sha256 = sha256Hex(pdf.bytes());
        try {
            storage.put(key, pdf.bytes());
        } catch (NotebookStorageException e) {
            // um timeout nao diz se o ficheiro chegou a ficar gravado, por isso a chave tambem vai para o log
            log.warn("Upload do caderno do estagio {} falhou: o ficheiro {} pode ter ficado orfao no S3",
                    internshipId, key, e);
            throw NotebookUnavailableException.onUpload(e);
        }
        return new StoredNotebook(key, sha256, pdf.bytes().length, pdf.templateVersion());
    }

    private byte[] download(Internship internship, int version) {
        NotebookDelivery delivery = deliveries.findByInternshipIdAndVersion(internship.getId(), version)
                .orElseThrow(NotebookDeliveryNotFoundException::new);
        Optional<byte[]> pdf;
        try {
            pdf = storage.get(delivery.getS3Key());
        } catch (NotebookStorageException e) {
            log.warn("Descarga da entrega {} falhou", delivery.getId(), e);
            throw NotebookUnavailableException.onDownload(e);
        }
        if (pdf.isEmpty()) {
            log.error("O ficheiro da entrega {} nao existe no S3: {}", delivery.getId(), delivery.getS3Key());
            throw new NotebookCorruptedException();
        }
        String sha256 = sha256Hex(pdf.get());
        if (!sha256.equals(delivery.getSha256())) {
            log.error("O ficheiro da entrega {} foi alterado no S3: {} tem o SHA-256 {} e o guardado e {}",
                    delivery.getId(), delivery.getS3Key(), sha256, delivery.getSha256());
            throw new NotebookCorruptedException();
        }
        return pdf.get();
    }

    private Internship internshipOfIntern(long internId, long internshipId) {
        return internships.findByIdAndInternId(internshipId, internId).orElseThrow(InternshipNotFoundException::new);
    }

    private Internship internshipOfSupervisor(long supervisorId, long internshipId) {
        return internships.findByIdAndSupervisorId(internshipId, supervisorId)
                .orElseThrow(InternshipNotFoundException::new);
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
