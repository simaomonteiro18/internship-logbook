package com.simaomonteiro.internshiplogbook.notebook;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

// o unico sitio por onde o texto do estagiario passa antes de ser gravado (decisao 10)
@Component
public class HtmlSanitizer {

    // alargar a lista e uma decisao de seguranca: um <img> faz o gerador do PDF ir buscar o URL (SSRF)
    private static final Safelist SAFELIST = Safelist.none()
            .addTags("b", "strong", "i", "em", "ul", "li", "p", "br");

    public String sanitize(String html) {
        // sem pretty print, para o texto gravado nao ganhar quebras de linha e indentacao que o estagiario nao escreveu
        Document.OutputSettings output = new Document.OutputSettings().prettyPrint(false);
        return Jsoup.clean(html, "", SAFELIST, output);
    }
}
