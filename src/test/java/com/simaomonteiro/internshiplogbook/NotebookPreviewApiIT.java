package com.simaomonteiro.internshiplogbook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.auth.IssuedTutorLink;
import com.simaomonteiro.internshiplogbook.auth.TutorLinkService;
import com.simaomonteiro.internshiplogbook.company.CompanyTutorRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

class NotebookPreviewApiIT extends IntegrationTest {

    // o relogio dos testes comeca na segunda-feira 14/09/2026, as 10:00 em Lisboa; o estagio comeca na terca 01/09,
    // por isso as semanas ate hoje sao as de 31/08, 07/09 e 14/09
    static final LocalDate START_DATE = LocalDate.of(2026, 9, 1);
    static final LocalDate END_DATE = LocalDate.of(2026, 12, 18);

    @Autowired
    TutorLinkService tutorLinkService;

    @Autowired
    CompanyTutorRepository tutors;

    long schoolA;
    long tutorA;
    long anaId;
    long anaInternship;
    long ruiInternship;
    long internshipInB;
    String ana;

    @BeforeEach
    void data() {
        schoolA = insertSchool("Escola Secundária A");
        long schoolB = insertSchool("Escola B");

        anaId = insertIntern(schoolA, "Ana Conceição", "ana@escola-a.pt", "palavra-passe-da-ana");
        long ruiId = insertIntern(schoolA, "Rui Lopes", "rui@escola-a.pt", "palavra-passe-do-rui");
        long carla = insertSupervisor(schoolA, "Carla Sousa", "carla@escola-a.pt", "palavra-passe-da-carla");
        long companyA = insertCompany(schoolA, "Oficina & Filhos Lda");
        tutorA = insertTutor(schoolA, companyA, "Rita Gomes", "rita@oficina.pt");
        anaInternship = insertInternship(schoolA, anaId, carla, tutorA, companyA, START_DATE, END_DATE, 300);
        ruiInternship = insertInternship(schoolA, ruiId, carla, tutorA, companyA, START_DATE, END_DATE, 300);

        long brunoId = insertIntern(schoolB, "Bruno Costa", "bruno@escola-b.pt", "palavra-passe-do-bruno");
        long diogo = insertSupervisor(schoolB, "Diogo Reis", "diogo@escola-b.pt", "palavra-passe-do-diogo");
        long companyB = insertCompany(schoolB, "Loja SA");
        long tutorB = insertTutor(schoolB, companyB, "Marta Pinto", "marta@loja.pt");
        internshipInB = insertInternship(schoolB, brunoId, diogo, tutorB, companyB, START_DATE, END_DATE, 400);

        ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
    }

    @Test
    void respondsWithAPdfShownInlineAndNeverStored() {
        ResponseEntity<byte[]> response = preview(anaInternship, ana);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new String(response.getBody(), 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(response.getHeaders().get(HttpHeaders.CONTENT_DISPOSITION)).containsExactly("inline");
        assertThat(response.getHeaders().get(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store");
    }

    @Test
    void coverIdentifiesTheInternship() {
        assertThat(PdfText.pages(pdf()).getFirst()).contains("Escola Secundária A", "Ana Conceição",
                "Oficina & Filhos Lda", "Rita Gomes", "Carla Sousa", "01/09/2026 a 18/12/2026", "300 horas");
    }

    @Test
    void onlyApprovedHoursCount() {
        insertRegistry("2026-09-02", "APPROVED", "09:00", "17:30", 60);
        insertRegistry("2026-09-03", "APPROVED", "09:00", "13:15", 0);
        insertRegistry("2026-09-04", "SUBMITTED", "09:00", "18:00", 60);
        insertRegistry("2026-09-08", "REJECTED", "09:00", "18:00", 60);
        insertRegistry("2026-09-09", "DRAFT", "09:00", "18:00", 60);
        insertRegistry("2026-09-10", "REVERSED", "09:00", "18:00", 60);

        List<String> pages = PdfText.pages(pdf());

        String hours = pages.stream().filter(page -> page.contains("Horas aprovadas")).findFirst().orElseThrow();
        assertThat(hours)
                .contains("02/09/2026 09:00 17:30 60 min 7h30", "03/09/2026 09:00 13:15 0 min 4h15")
                .contains("Total aprovado: 11h45", "Horas exigidas: 300h00")
                .doesNotContain("04/09/2026", "08/09/2026", "09/09/2026");
        assertThat(pages).noneMatch(page -> page.contains("10/09/2026"));
    }

    @Test
    void everyPageHasTheWatermark() {
        insertRegistry("2026-09-02", "APPROVED", "09:00", "17:30", 60);
        insertWeek("2026-09-07", "<p>Uma frase comprida sobre o trabalho.</p>".repeat(100), "<p>Reflexão</p>");

        assertThat(PdfText.pages(pdf())).hasSizeGreaterThan(6)
                .allSatisfy(page -> assertThat(page).contains("PRÉ-VISUALIZAÇÃO"));
    }

    @Test
    void missingPageListsWhatIsLeftToDo() {
        insertRegistry("2026-09-02", "APPROVED", "09:00", "17:30", 60);
        insertRegistry("2026-09-04", "SUBMITTED", "09:00", "18:00", 60);
        insertRegistry("2026-09-08", "REJECTED", "09:00", "18:00", 60);
        insertRegistry("2026-09-09", "DRAFT", "09:00", "18:00", 60);
        insertRegistry("2026-09-11", "DRAFT", "09:00", "18:00", 60);
        insertWeek("2026-09-07", "<p>Montagem</p>", "");
        // um editor vazio grava HTML sem texto: a semana continua por descrever
        insertWeek("2026-09-14", "<p><br></p>", "<p>Só a reflexão</p>");
        insertFinalSection("<p>Oficina de reparação</p>", "<p>&nbsp;</p>");

        // logo a seguir a capa
        assertThat(PdfText.pages(pdf()).get(1).lines().map(String::strip).filter(line -> !line.isEmpty())).containsExactly(
                "PRÉ-VISUALIZAÇÃO",
                "O que falta",
                "Registos de horas por validar", "04/09/2026",
                "Registos de horas rejeitados", "08/09/2026",
                "Rascunhos por submeter", "Número de rascunhos: 2",
                "Semanas sem descrição", "31/08/2026 a 06/09/2026", "14/09/2026 a 20/09/2026",
                "Parte final por escrever", "Autoavaliação",
                "Faltam 292 h 30 min aprovadas para as 300 exigidas.");
    }

    @Test
    void missingFinalSectionListsBothTexts() {
        assertThat(PdfText.pages(pdf()).get(1))
                .containsSubsequence("Parte final por escrever", "Caracterização da empresa", "Autoavaliação");
    }

    @Test
    void completeNotebookSaysNothingIsMissing() {
        insertRegistry("2026-09-02", "APPROVED", "09:00", "17:30", 60);
        // um registo revertido nao e uma coisa por fazer
        insertRegistry("2026-09-10", "REVERSED", "09:00", "18:00", 60);
        for (String week : List.of("2026-08-31", "2026-09-07", "2026-09-14")) {
            insertWeek(week, "<p>Trabalho</p>", "");
        }
        insertFinalSection("<p>Oficina</p>", "<p>Cumpri</p>");
        jdbcTemplate.update("UPDATE internship SET required_hours = 7 WHERE id = ?", anaInternship);

        assertThat(PdfText.pages(pdf()).get(1).lines().map(String::strip).filter(line -> !line.isEmpty()))
                .containsExactly("PRÉ-VISUALIZAÇÃO", "O que falta", "Nada em falta.");
    }

    // a ultima semana e a do fim do estagio, mesmo que a pre-visualizacao seja pedida depois
    @Test
    void missingWeeksStopAtTheEndOfTheInternship() {
        CLOCK.set(Instant.parse("2027-01-20T10:00:00Z"));
        ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");

        assertThat(PdfText.all(pdf())).contains("14/12/2026 a 20/12/2026").doesNotContain("21/12/2026");
    }

    // "hoje" e o dia em Lisboa: as 23:30 UTC de domingo 20/09 ja e segunda 21/09 em Lisboa (horario de verao)
    @Test
    void currentWeekIsTheOneInLisbon() {
        CLOCK.set(Instant.parse("2026-09-20T22:30:00Z"));
        ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
        assertThat(PdfText.all(pdf())).as("domingo 23:30 em Lisboa").doesNotContain("21/09/2026 a 27/09/2026");

        CLOCK.set(Instant.parse("2026-09-20T23:30:00Z"));
        ana = accessToken("intern", "ana@escola-a.pt", "palavra-passe-da-ana");
        assertThat(PdfText.all(pdf())).as("segunda 00:30 em Lisboa").contains("21/09/2026 a 27/09/2026");
    }

    @Test
    void formattedTextAndAccentsReachThePdfInOrder() {
        insertWeek("2026-09-07", "<p>Instalação de <b>quadros elétricos</b> e <i>ligações</i></p>"
                + "<ul><li>Cablagem à mão</li><li>Medição de tensões</li></ul>", "<p>Não foi fácil, mas consegui</p>");
        insertWeek("2026-09-14", "<p>Manutenção</p>", "");
        insertFinalSection("<p>Oficina de reparação</p>", "<p>Evoluí em <strong>autonomia</strong></p>");

        assertThat(PdfText.all(pdf()))
                .contains("Instalação de", "quadros elétricos", "ligações", "Cablagem à mão", "Medição de tensões",
                        "Evoluí em", "autonomia")
                .containsSubsequence("Semana de 07/09/2026 a 13/09/2026", "Não foi fácil, mas consegui",
                        "Semana de 14/09/2026 a 20/09/2026", "Manutenção",
                        "Caracterização da empresa", "Oficina de reparação", "Autoavaliação", "Evoluí em");
    }

    // a linha entra por SQL, sem passar pelo sanitizador da gravacao: o texto volta a ser limpo antes do template
    @Test
    void scriptWrittenDirectlyInTheDatabaseDoesNotReachThePdf() {
        insertWeek("2026-09-07", "<p>Texto da semana</p><script>alert('intruso')</script>",
                "<p>Reflexão</p><style>.watermark { display: none }</style>");
        insertFinalSection("<p>Empresa</p><script>intruso()</script>", "<script>intruso()</script>");

        List<String> pages = PdfText.pages(pdf());

        assertThat(String.join("\n", pages)).contains("Texto da semana").doesNotContain("intruso", "script", "alert");
        assertThat(pages).as("o <style> injetado nao esconde a marca de agua")
                .allSatisfy(page -> assertThat(page).contains("PRÉ-VISUALIZAÇÃO"));
        // so com um script, a autoavaliacao esta vazia
        assertThat(pages.get(1)).contains("Parte final por escrever", "Autoavaliação");
    }

    // acesso

    @Test
    void anotherInternsNotebookGives404() {
        assertThat(preview(ruiInternship, ana).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(preview(999_999, ana).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // teste de fuga: a Ana nao chega ao caderno da escola B, e o dela nao traz nada de la
    @Test
    void internOfSchoolADoesNotReachNotebookOfSchoolB() {
        ResponseEntity<byte[]> response = preview(internshipInB, ana);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).doesNotContain("Bruno", "Loja");
        assertThat(PdfText.all(pdf())).doesNotContain("Escola B", "Bruno", "Loja SA", "Marta", "Diogo");
    }

    // o tutor tem o mesmo id que a estagiaria, na mesma escola: so o role o impede de ver o caderno
    @Test
    void supervisorAndTutorGet403AndNoTokenGives401() {
        assertThat(tutorA).isEqualTo(anaId);
        String carla = accessToken("supervisor", "carla@escola-a.pt", "palavra-passe-da-carla");

        assertThat(preview(anaInternship, carla).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(preview(anaInternship, tutorToken()).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(api().get().uri("/api/internships/{i}/notebook/preview", anaInternship).retrieve()
                .toBodilessEntity().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private byte[] pdf() {
        ResponseEntity<byte[]> response = preview(anaInternship, ana);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private ResponseEntity<byte[]> preview(long internshipId, String token) {
        return api().get()
                .uri("/api/internships/{i}/notebook/preview", internshipId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .accept(MediaType.APPLICATION_PDF)
                .retrieve()
                .toEntity(byte[].class);
    }

    private String tutorToken() {
        IssuedTutorLink link = tutorLinkService.issue(asTenant(schoolA, () -> tutors.findById(tutorA).orElseThrow()));
        return api().post()
                .uri("/api/auth/tutor/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("token", link.token()))
                .retrieve()
                .body(LoginResponse.class)
                .accessToken();
    }

    private void insertRegistry(String workDate, String status, String start, String end, int breakMinutes) {
        jdbcTemplate.update("""
                INSERT INTO hour_registry (tenant_id, internship_id, work_date, start_time, end_time, break_minutes,
                                           status, created_at, updated_at)
                VALUES (?, ?, ?::date, ?::time, ?::time, ?, ?, now(), now())
                """, schoolA, anaInternship, workDate, start, end, breakMinutes, status);
    }

    private void insertWeek(String weekStart, String description, String reflection) {
        jdbcTemplate.update("""
                INSERT INTO weekly_activity
                    (tenant_id, internship_id, week_start, description_html, reflection_html, created_at, updated_at)
                VALUES (?, ?, ?::date, ?, ?, now(), now())
                """, schoolA, anaInternship, weekStart, description, reflection);
    }

    private void insertFinalSection(String companyDescription, String selfAssessment) {
        jdbcTemplate.update("""
                INSERT INTO notebook_final_section
                    (tenant_id, internship_id, company_description_html, self_assessment_html, created_at, updated_at)
                VALUES (?, ?, ?, ?, now(), now())
                """, schoolA, anaInternship, companyDescription, selfAssessment);
    }
}
