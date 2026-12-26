package com.simaomonteiro.internshiplogbook.notebook;

import com.openhtmltopdf.util.Diagnostic;
import com.openhtmltopdf.util.XRLogger;
import java.util.logging.Level;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;

// por omissao, o OpenHTMLtoPDF escreve diretamente na consola, com o seu proprio formato e varias linhas por PDF. Assim
// passa pelo log da aplicacao e obedece ao logging.level
class PdfLibraryLogger implements XRLogger {

    @Override
    public void log(String where, Level level, String message) {
        event(where, level).log(message);
    }

    @Override
    public void log(String where, Level level, String message, Throwable error) {
        event(where, level).setCause(error).log(message);
    }

    // o nivel e o do logging.level, e nao um que a biblioteca escolha
    @Override
    public void setLevel(String logger, Level level) {
    }

    @Override
    public boolean isLogLevelEnabled(Diagnostic diagnostic) {
        return LoggerFactory.getLogger(diagnostic.getLogMessageId().getWhere())
                .isEnabledForLevel(slf4j(diagnostic.getLevel()));
    }

    private static LoggingEventBuilder event(String where, Level level) {
        return LoggerFactory.getLogger(where).atLevel(slf4j(level));
    }

    private static org.slf4j.event.Level slf4j(Level level) {
        if (level.intValue() >= Level.SEVERE.intValue()) {
            return org.slf4j.event.Level.ERROR;
        }
        if (level.intValue() >= Level.WARNING.intValue()) {
            return org.slf4j.event.Level.WARN;
        }
        return level.intValue() >= Level.INFO.intValue() ? org.slf4j.event.Level.INFO : org.slf4j.event.Level.DEBUG;
    }
}
