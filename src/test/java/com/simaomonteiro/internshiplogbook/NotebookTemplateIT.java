package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

// de onde vem o template do caderno de cada escola (decisao 6)
@ExtendWith(OutputCaptureExtension.class)
class NotebookTemplateIT extends NotebookDeliveryTestBase {

    static final String UNAVAILABLE = "Não foi possível carregar o modelo do caderno da tua escola. Tenta mais tarde.";

    String keyA;

    @BeforeEach
    void templateKey() {
        keyA = "templates/school-" + schoolA + "/caderno.html";
    }

    @Test
    void schoolWithoutKeyUsesTheTemplateInTheJar() {
        delivered();

        assertThat(deliveredText(1)).contains("Caderno de estágio", "Caracterização da empresa");
        assertThat(templateVersions()).containsExactly(jarTemplateSha256());
    }

    // o ficheiro substituido na mesma chave vale logo na entrega seguinte: nao ha cache
    @Test
    void schoolWithKeyUsesItsTemplateAndAReplacedFileIsAnotherVersion() {
        byte[] first = template("Relatório da Escola A, edição um");
        byte[] second = template("Relatório da Escola A, edição dois");
        useTemplate(schoolA, keyA);

        putTemplate(keyA, first);
        assertThat(PdfText.all(previewPdf(internship, ana))).contains("edição um", "Ana Conceição");
        delivered();
        assertThat(reopen(internship, carla, Map.of("reason", "Corrigir")).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        putTemplate(keyA, second);
        delivered();

        assertThat(deliveredText(1)).contains("Relatório da Escola A, edição um", "Ana Conceição")
                .doesNotContain("Caracterização da empresa");
        assertThat(deliveredText(2)).contains("Relatório da Escola A, edição dois");
        assertThat(templateVersions()).containsExactly(sha256Hex(first), sha256Hex(second));
    }

    @Test
    void keyWithoutFileGives503(CapturedOutput output) {
        useTemplate(schoolA, keyA);

        assertNothingIsGenerated(output);
    }

    // uma propriedade que nao existe, uma expressao por fechar, e um ficheiro gravado em ISO-8859-1
    @Test
    void templateThatCannotBeProcessedGives503(CapturedOutput output) {
        useTemplate(schoolA, keyA);
        for (byte[] broken : List.of(
                "<html><body><p th:text=\"${notebook.naoExiste}\"></p></body></html>".getBytes(StandardCharsets.UTF_8),
                "<html><body><p th:text=\"${notebook.internName\"></p></body></html>".getBytes(StandardCharsets.UTF_8),
                "<html><body><p>Relatório</p></body></html>".getBytes(StandardCharsets.ISO_8859_1))) {
            putTemplate(keyA, broken);

            assertNothingIsGenerated(output);
        }

        // corrigido o ficheiro, a escola volta a entregar sem mais nada
        putTemplate(keyA, template("Relatório corrigido"));
        delivered();
        assertThat(deliveredText(1)).contains("Relatório corrigido");
    }

    @Test
    void templateOfSchoolAIsNotUsedBySchoolB() {
        long schoolB = insertSchool("Escola B");
        long bruno = insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        long diogo = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        long company = insertCompany(schoolB, "Loja SA");
        long marta = insertTutor(schoolB, company, "Marta Pinto", "marta@loja.pt");
        long internshipB = insertInternship(schoolB, bruno, diogo, marta, company, START_DATE, END_DATE, 100);
        String tokenB = accessToken("intern", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        useTemplate(schoolA, keyA);
        putTemplate(keyA, template("Modelo só da A"));

        assertThat(PdfText.all(previewPdf(internshipB, tokenB))).contains("Bruno Costa", "Caracterização da empresa")
                .doesNotContain("Modelo só da A");

        String keyB = "templates/school-" + schoolB + "/caderno.html";
        useTemplate(schoolB, keyB);
        putTemplate(keyB, template("Modelo só da B"));
        assertThat(PdfText.all(previewPdf(internshipB, tokenB))).contains("Modelo só da B").doesNotContain("Modelo só da A");
        assertThat(PdfText.all(previewPdf(internship, ana))).contains("Modelo só da A").doesNotContain("Modelo só da B");
    }

    // a chave e gravada a mao: um engano nao pode por um caderno entregue a servir de template
    @Test
    void databaseRefusesAKeyOutsideTemplates() {
        assertThatThrownBy(() -> useTemplate(schoolA, "schools/" + schoolA + "/caderno.html"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_school_pdf_template_key");
    }

    private static byte[] template(String title) {
        return """
                <!DOCTYPE html>
                <html xmlns:th="http://www.thymeleaf.org">
                <head><style>body { font-family: 'Liberation Sans'; }</style></head>
                <body><h1>%s</h1><p th:text="${notebook.internName}"></p></body>
                </html>
                """.formatted(title).getBytes(StandardCharsets.UTF_8);
    }

    // a pre-visualizacao e a entrega dao 503 em JSON, e por isso sem o caderno do jar, e fica tudo como estava
    private void assertNothingIsGenerated(CapturedOutput output) {
        List<String> keysBefore = keys();
        long errorsBefore = templateErrors(output);

        ResponseEntity<Map<String, Object>> preview = call(HttpMethod.GET, ana, previewPath(internship), null).toEntity(OBJECT);
        ResponseEntity<Map<String, Object>> delivery = deliver();

        for (ResponseEntity<Map<String, Object>> response : List.of(preview, delivery)) {
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(response.getBody()).containsEntry("detail", UNAVAILABLE);
        }
        assertThat(deliveryRows()).isEmpty();
        assertThat(outboxCount()).isZero();
        assertThat(keys()).isEqualTo(keysBefore);
        assertThat(templateErrors(output) - errorsBefore).as("um ERROR por pedido, com a escola e a chave").isEqualTo(2);
    }

    private long templateErrors(CapturedOutput output) {
        return output.getOut().lines()
                .filter(line -> line.contains("ERROR") && line.contains("template da escola " + schoolA) && line.contains(keyA))
                .count();
    }

    private byte[] previewPdf(long internshipId, String token) {
        ResponseEntity<byte[]> response = call(HttpMethod.GET, token, previewPath(internshipId), null).toEntity(byte[].class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private static String previewPath(long internshipId) {
        return "/api/internships/" + internshipId + "/notebook/preview";
    }

    private String deliveredText(int version) {
        return PdfText.all(file((String) deliveryRows().get(version - 1).get("s3_key")));
    }

    private List<Object> templateVersions() {
        return deliveryRows().stream().map(row -> row.get("template_version")).toList();
    }
}
