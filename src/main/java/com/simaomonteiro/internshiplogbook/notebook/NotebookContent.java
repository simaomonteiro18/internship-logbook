package com.simaomonteiro.internshiplogbook.notebook;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

// tudo o que o template mostra, ja fora da base de dados: o PDF e gerado sem ligacao nenhuma aberta. E public porque o
// template le estes valores por reflexao. Os textos *Html vem do HtmlSanitizer
public record NotebookContent(
        long schoolId,
        String schoolName,
        String internName,
        String companyName,
        String tutorName,
        String supervisorName,
        LocalDate startDate,
        LocalDate endDate,
        int requiredHours,
        List<ApprovedDay> approvedDays,
        List<Week> weeks,
        String companyDescriptionHtml,
        String selfAssessmentHtml,
        Missing missing) {

    public record ApprovedDay(LocalDate date, LocalTime start, LocalTime end, int breakMinutes, long workedMinutes) {

        public String worked() {
            return hoursAndMinutes(workedMinutes);
        }
    }

    public record Week(LocalDate start, String descriptionHtml, String reflectionHtml) {

        public LocalDate end() {
            return start.plusDays(6);
        }
    }

    // so aparece na pre-visualizacao; as semanas sao identificadas pela segunda-feira
    public record Missing(
            List<LocalDate> submittedDates,
            List<LocalDate> rejectedDates,
            long drafts,
            List<LocalDate> weeksWithoutDescription,
            boolean companyDescription,
            boolean selfAssessment) {

        public boolean finalSection() {
            return companyDescription || selfAssessment;
        }

        public boolean nothing() {
            return submittedDates.isEmpty() && rejectedDates.isEmpty() && drafts == 0
                    && weeksWithoutDescription.isEmpty() && !finalSection();
        }
    }

    public String approvedTotal() {
        return hoursAndMinutes(approvedMinutes());
    }

    // um aviso, e nao uma coisa em falta: esta fora do Missing para nao entrar na regra de entrega nem na lista do 409,
    // porque um defice pode ser justificado (decisao 7)
    public boolean hoursShort() {
        return shortfallMinutes() > 0;
    }

    public String hoursShortWarning() {
        long minutes = shortfallMinutes() % 60;
        String shortfall = shortfallMinutes() / 60 + " h" + (minutes == 0 ? "" : " " + minutes + " min");
        return "Faltam " + shortfall + " aprovadas para as " + requiredHours + " exigidas.";
    }

    private long shortfallMinutes() {
        return requiredHours * 60L - approvedMinutes();
    }

    private long approvedMinutes() {
        return approvedDays.stream().mapToLong(ApprovedDay::workedMinutes).sum();
    }

    private static String hoursAndMinutes(long minutes) {
        return "%dh%02d".formatted(minutes / 60, minutes % 60);
    }
}
