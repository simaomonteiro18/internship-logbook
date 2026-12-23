package com.simaomonteiro.internshiplogbook.outbox;

// so o job do outbox chama isto, sempre fora de uma transacao (decisao 5). Uma falha lanca excecao
public interface EmailSender {

    void send(OutgoingEmail email);
}
