package com.simaomonteiro.internshiplogbook.notebook;

import static org.assertj.core.api.Assertions.assertThat;

import com.simaomonteiro.internshiplogbook.PdfText;
import com.simaomonteiro.internshiplogbook.notebook.NotebookContent.ApprovedDay;
import com.simaomonteiro.internshiplogbook.notebook.NotebookContent.Missing;
import com.simaomonteiro.internshiplogbook.notebook.NotebookContent.Week;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.junit.jupiter.api.Test;

class NotebookPdfGeneratorTest {

    static final String WATERMARK = "PRÉ-VISUALIZAÇÃO";
    static final Missing NOTHING_MISSING = new Missing(List.of(), List.of(), 0, List.of(), false, false);

    final NotebookPdfGenerator generator = new NotebookPdfGenerator(new ClasspathNotebookTemplateSource());

    @Test
    void deliveredNotebookHasNeitherWatermarkNorMissingPage() {
        NotebookContent notebook = notebook(List.of(), "<p>Texto</p>");

        String preview = PdfText.all(generator.generate(notebook, true).bytes());
        String delivered = PdfText.all(generator.generate(notebook, false).bytes());

        assertThat(preview).contains(WATERMARK, "O que falta", "Nada em falta.");
        assertThat(delivered).contains("Ana Silva").doesNotContain(WATERMARK, "O que falta", "Nada em falta.");
    }

    // com o texto e a tabela a passar de uma pagina, as paginas de continuacao tambem levam a marca de agua
    @Test
    void watermarkIsOnTheContinuationPagesToo() {
        List<ApprovedDay> days = IntStream.range(0, 90)
                .mapToObj(i -> new ApprovedDay(LocalDate.of(2026, 9, 1).plusDays(i), LocalTime.of(9, 0),
                        LocalTime.of(17, 30), 60, 450))
                .toList();

        List<String> pages = PdfText.pages(generator.generate(notebook(days, "<p>Texto longo.</p>".repeat(200)), true).bytes());

        assertThat(pages).hasSizeGreaterThan(8).allSatisfy(page -> assertThat(page).contains(WATERMARK));
        assertThat(pages.stream().filter(page -> page.contains("Entrada"))).as("cabecalho da tabela").hasSizeGreaterThan(1);
    }

    // o caderno usa so a fonte do jar, embebida: os acentos nao dependem das fontes do servidor nem do leitor
    @Test
    void everyFontIsLiberationSansAndEmbedded() throws IOException {
        byte[] pdf = generator.generate(notebook(List.of(), "<p>Normal <b>negrito</b> <i>itálico</i> <b><i>ambos</i></b></p>"
                + "<ul><li>Lista</li></ul>"), true).bytes();

        try (PDDocument document = Loader.loadPDF(pdf)) {
            for (PDPage page : document.getPages()) {
                for (var name : page.getResources().getFontNames()) {
                    PDFont font = page.getResources().getFont(name);
                    assertThat(font.getName()).contains("LiberationSans");
                    assertThat(font.isEmbedded()).isTrue();
                }
            }
        }
    }

    // o hash do template e a versao das entregas, por isso nao pode depender do sistema em que o jar foi feito
    @Test
    void jarTemplateHasTheSameLineEndingsEverywhere() {
        assertThat(new ClasspathNotebookTemplateSource().load(1).content()).doesNotContain("\r");
    }

    // SSRF: nem um template com recursos externos faz o servidor ir busca-los (decisao 10)
    @Test
    void templateWithExternalResourcesMakesNoRequest() throws IOException {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort();
            String template = """
                    <html><head>
                    <link rel="stylesheet" href="%1$s/estilo.css"/>
                    <style>
                    @import url('%1$s/importado.css');
                    @font-face { font-family: 'Externa'; src: url('%1$s/fonte.ttf'); }
                    body { font-family: 'Externa', 'Liberation Sans'; background-image: url('%1$s/fundo.png'); }
                    li { list-style-image: url('%1$s/marca.png'); }
                    </style></head>
                    <body><p th:text="${notebook.internName}"></p><img src="%1$s/foto.png"/><ul><li>Um</li></ul>
                    <object data="%1$s/objeto.pdf" type="application/pdf"></object></body></html>
                    """.formatted(url);
            NotebookPdfGenerator external = new NotebookPdfGenerator(schoolId -> new NotebookTemplate(template, null));

            byte[] pdf = external.generate(notebook(List.of(), ""), true).bytes();

            assertThat(PdfText.all(pdf)).contains("Ana Silva", "Um");
            assertThat(requests).hasValue(0);

            // o contador conta mesmo: um pedido de verdade chega ao servidor
            URI.create(url + "/foto.png").toURL().openStream().close();
            assertThat(requests).hasValue(1);
        } finally {
            server.stop(0);
        }
    }

    // o nome entra com th:text: marcacao num nome aparece como texto, nao como HTML
    @Test
    void namesAreEscaped() {
        NotebookContent notebook = new NotebookContent(1, "Escola", "Ana <b>Silva</b> & Filhos", "Oficina", "Rita", "Carla",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300, List.of(), List.of(), "", "", NOTHING_MISSING);

        assertThat(PdfText.all(generator.generate(notebook, false).bytes())).contains("Ana <b>Silva</b> & Filhos");
    }

    private static NotebookContent notebook(List<ApprovedDay> days, String text) {
        return new NotebookContent(1, "Escola A", "Ana Silva", "Oficina Lda", "Rita Gomes", "Carla Sousa",
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 18), 300, days,
                List.of(new Week(LocalDate.of(2026, 9, 7), text, text)), text, text, NOTHING_MISSING);
    }
}
