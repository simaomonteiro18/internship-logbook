package com.simaomonteiro.internshiplogbook;

import com.simaomonteiro.internshiplogbook.auth.IssuedTutorLink;
import com.simaomonteiro.internshiplogbook.auth.TutorLinkDelivery;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// entrega falsa dos testes: guarda os links em vez de os enviar, para o teste poder usar o token
public class RecordingTutorLinkDelivery implements TutorLinkDelivery {

    private final List<IssuedTutorLink> delivered = new CopyOnWriteArrayList<>();

    @Override
    public void deliver(IssuedTutorLink link) {
        delivered.add(link);
    }

    List<IssuedTutorLink> deliveredTo(long tutorId) {
        return delivered.stream().filter(link -> link.tutorId() == tutorId).toList();
    }

    List<IssuedTutorLink> all() {
        return List.copyOf(delivered);
    }

    void clear() {
        delivered.clear();
    }
}
