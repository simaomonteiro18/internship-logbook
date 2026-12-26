package com.simaomonteiro.internshiplogbook.notebook;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.outputdevice.helper.ExternalResourceControlPriority;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.util.XRLog;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Locale;
import java.util.Map;
import org.jsoup.Jsoup;
import org.jsoup.helper.W3CDom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.exceptions.TemplateEngineException;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import org.w3c.dom.Document;

@Component
public class NotebookPdfGenerator {

    static final String FONT_FAMILY = "Liberation Sans";

    private static final Logger log = LoggerFactory.getLogger(NotebookPdfGenerator.class);
    private static final Locale PORTUGUESE = Locale.of("pt", "PT");

    static {
        XRLog.setLoggerImpl(new PdfLibraryLogger());
    }

    private final NotebookTemplateSource templates;
    private final TemplateEngine engine;

    public NotebookPdfGenerator(NotebookTemplateSource templates) {
        this.templates = templates;
        StringTemplateResolver resolver = new StringTemplateResolver();
        resolver.setTemplateMode(TemplateMode.HTML);
        this.engine = new TemplateEngine();
        this.engine.setTemplateResolver(resolver);
    }

    public NotebookPdf generate(NotebookContent notebook, boolean preview) {
        NotebookTemplate template = templates.load(notebook.schoolId());
        String html = fill(template, notebook, preview);
        return new NotebookPdf(toPdf(new W3CDom().fromJsoup(Jsoup.parse(html))), template.version());
    }

    private String fill(NotebookTemplate template, NotebookContent notebook, boolean preview) {
        try {
            return engine.process(template.content(),
                    new Context(PORTUGUESE, Map.of("notebook", notebook, "preview", preview)));
        } catch (TemplateEngineException e) {
            if (template.s3Key() == null) {
                throw e;
            }
            log.error("O template da escola {} tem um erro: {}", notebook.schoolId(), template.s3Key(), e);
            throw NotebookUnavailableException.onTemplate(e);
        }
    }

    private static byte[] toPdf(Document document) {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        PdfRendererBuilder builder = new PdfRendererBuilder();
        // nenhum recurso e carregado, nem http nem file nem data: um URL no template ou no texto fazia o servidor ir
        // busca-lo (SSRF, decisao 10). Recusar antes de resolver chega; o depois e a segunda barreira
        builder.useExternalResourceAccessControl((uri, type) -> false,
                ExternalResourceControlPriority.RUN_BEFORE_RESOLVING_URI);
        builder.useExternalResourceAccessControl((uri, type) -> false,
                ExternalResourceControlPriority.RUN_AFTER_RESOLVING_URI);
        // a fonte vai no jar e dentro do PDF, para os acentos nao dependerem das fontes do servidor
        addFont(builder, "LiberationSans-Regular.ttf", 400, FontStyle.NORMAL);
        addFont(builder, "LiberationSans-Bold.ttf", 700, FontStyle.NORMAL);
        addFont(builder, "LiberationSans-Italic.ttf", 400, FontStyle.ITALIC);
        addFont(builder, "LiberationSans-BoldItalic.ttf", 700, FontStyle.ITALIC);
        builder.withW3cDocument(document, null);
        builder.toStream(pdf);
        try {
            builder.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return pdf.toByteArray();
    }

    private static void addFont(PdfRendererBuilder builder, String file, int weight, FontStyle style) {
        builder.useFont(() -> open("fonts/" + file), FONT_FAMILY, weight, style, true);
    }

    private static InputStream open(String path) {
        try {
            return new ClassPathResource(path).getInputStream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
