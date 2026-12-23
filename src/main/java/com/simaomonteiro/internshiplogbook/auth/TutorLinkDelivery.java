package com.simaomonteiro.internshiplogbook.auth;

// chamada dentro da transacao que cria o link: a implementacao por email (passo 5) grava uma linha no outbox e nunca
// envia o email ela propria (decisao 5)
public interface TutorLinkDelivery {

    void deliver(IssuedTutorLink link);
}
