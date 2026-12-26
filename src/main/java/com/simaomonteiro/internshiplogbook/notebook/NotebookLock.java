package com.simaomonteiro.internshiplogbook.notebook;

import org.springframework.stereotype.Component;

// depois da entrega, o estagiario nao muda o texto nem os registos de horas, e nenhum registo se reverte, ate o
// professor reabrir o caderno (decisao 7). Quem vai escrever chama isto com a linha do estagio ja bloqueada (findWithLock...): sem o bloqueio, uma
// entrega podia ficar gravada entre esta verificacao e a escrita
@Component
public class NotebookLock {

    private final NotebookDeliveryRepository deliveries;

    NotebookLock(NotebookDeliveryRepository deliveries) {
        this.deliveries = deliveries;
    }

    public void ensureOpen(long internshipId) {
        if (isLocked(internshipId)) {
            throw NotebookLockedException.forIntern();
        }
    }

    // para reverter um registo, seja quem for que o reverte
    public void ensureReversible(long internshipId) {
        if (isLocked(internshipId)) {
            throw NotebookLockedException.forReversal();
        }
    }

    private boolean isLocked(long internshipId) {
        return deliveries.findLocking(internshipId).isPresent();
    }
}
