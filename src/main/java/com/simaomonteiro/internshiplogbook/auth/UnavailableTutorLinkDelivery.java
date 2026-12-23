package com.simaomonteiro.internshiplogbook.auth;

import org.springframework.stereotype.Component;

// sem entrega real ate ao passo 5. Falha em vez de ignorar: um link criado e nunca entregue revogava o anterior e
// deixava o tutor sem acesso, sem ninguem dar por isso. A excecao desfaz a transacao e o link anterior continua valido
@Component
class UnavailableTutorLinkDelivery implements TutorLinkDelivery {

    @Override
    public void deliver(IssuedTutorLink link) {
        throw new IllegalStateException("A entrega de links do tutor ainda nao esta implementada (passo 5)");
    }
}
