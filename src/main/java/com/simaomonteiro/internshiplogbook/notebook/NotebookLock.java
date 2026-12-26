package com.simaomonteiro.internshiplogbook.notebook;

import org.springframework.stereotype.Component;

// depois da entrega, o estagiario nao muda o texto nem os registos de horas ate o professor reabrir o caderno
// (decisao 7). Quem vai escrever chama isto com a linha do estagio ja bloqueada (findWithLock...): sem o bloqueio, uma
// entrega podia ficar gravada entre esta verificacao e a escrita
@Component
public class NotebookLock {

    private final NotebookDeliveryRepository deliveries;

    NotebookLock(NotebookDeliveryRepository deliveries) {
        this.deliveries = deliveries;
    }

    public void ensureOpen(long internshipId) {
        if (deliveries.findLocking(internshipId).isPresent()) {
            throw new NotebookLockedException();
        }
    }
}
