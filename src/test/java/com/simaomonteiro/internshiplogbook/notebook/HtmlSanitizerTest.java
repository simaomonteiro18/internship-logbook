package com.simaomonteiro.internshiplogbook.notebook;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HtmlSanitizerTest {

    final HtmlSanitizer sanitizer = new HtmlSanitizer();

    @Test
    void keepsBoldItalicListsAndParagraphs() {
        String html = "<p>Semana de <b>montagem</b> e <i>testes</i>.</p><ul><li>Quadros</li><li>Cablagem</li></ul>";

        assertThat(sanitizer.sanitize(html)).isEqualTo(html);
    }

    // os editores costumam produzir <strong> e <em> em vez de <b> e <i>
    @Test
    void keepsStrongEmAndLineBreaks() {
        String html = "<p><strong>Forte</strong>, <em>ênfase</em> e uma quebra<br>de linha</p>";

        assertThat(sanitizer.sanitize(html)).isEqualTo(html);
    }

    @Test
    void lineBreakIsKeptAndLinesAreNotJoined() {
        assertThat(sanitizer.sanitize("linha um<br>linha dois")).isEqualTo("linha um<br>linha dois");
    }

    @Test
    void strongLosesItsAttributeAndKeepsTheTag() {
        assertThat(sanitizer.sanitize("<strong style=\"color:red;font-size:20pt\">importante</strong>"))
                .isEqualTo("<strong>importante</strong>");
    }

    @Test
    void removesScriptWithItsContent() {
        assertThat(sanitizer.sanitize("<p>Olá</p><script>alert('x')</script><p>Adeus</p>"))
                .isEqualTo("<p>Olá</p><p>Adeus</p>");
    }

    // um <img> no PDF fazia o servidor ir buscar o URL (decisao 10)
    @Test
    void removesImage() {
        assertThat(sanitizer.sanitize("<p>Foto <img src=\"http://169.254.169.254/latest/meta-data/\"> do posto</p>"))
                .isEqualTo("<p>Foto  do posto</p>");
    }

    @Test
    void removesLinkButKeepsItsText() {
        assertThat(sanitizer.sanitize("<p>Ver <a href=\"https://exemplo.pt\">o manual</a>.</p>"))
                .isEqualTo("<p>Ver o manual.</p>");
    }

    @Test
    void removesStyleWithItsContent() {
        assertThat(sanitizer.sanitize("<style>p { color: red }</style><p>Texto</p>")).isEqualTo("<p>Texto</p>");
    }

    @Test
    void removesAllAttributesFromAllowedTags() {
        String html = "<p class=\"x\" style=\"color:red\" onclick=\"alert(1)\">Texto <b id=\"y\" style=\"font-size:20pt\">forte</b>"
                + " e <i title=\"t\">inclinado</i><br class=\"z\"><em lang=\"pt\">fim</em></p>"
                + "<ul type=\"disc\"><li value=\"3\" onmouseover=\"alert(2)\">Um</li></ul>";

        assertThat(sanitizer.sanitize(html))
                .isEqualTo("<p>Texto <b>forte</b> e <i>inclinado</i><br><em>fim</em></p><ul><li>Um</li></ul>");
    }

    @Test
    void cleansBlockPastedFromWordAndKeepsTheText() {
        String word = "<!--[if gte mso 9]><xml><o:OfficeDocumentSettings><o:AllowPNG/></o:OfficeDocumentSettings></xml><![endif]-->"
                + "<p class=\"MsoNormal\" style=\"margin-bottom:0cm;line-height:normal\">"
                + "<span style=\"font-size:12.0pt;font-family:&quot;Arial&quot;,sans-serif;color:#1F3864\">"
                + "<font face=\"Calibri\" color=\"red\" size=\"4\">Montagem de <b>quadros elétricos</b> na obra</font>"
                + "</span><o:p></o:p></p>"
                + "<ul style=\"margin-top:0cm\" type=\"disc\"><li class=\"MsoListParagraph\" style=\"mso-list:l0 level1 lfo1\">"
                + "<span lang=\"PT\" class=\"SpellE\">Ensaios</span> de isolamento</li></ul>";

        assertThat(sanitizer.sanitize(word))
                .isEqualTo("<p>Montagem de <b>quadros elétricos</b> na obra</p><ul><li>Ensaios de isolamento</li></ul>");
    }

    @Test
    void escapesPlainTextThatLooksLikeMarkup() {
        assertThat(sanitizer.sanitize("<p>5 < 6 & 7 > 3</p>")).isEqualTo("<p>5 &lt; 6 &amp; 7 &gt; 3</p>");
    }
}
