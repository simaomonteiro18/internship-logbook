package com.simaomonteiro.internshiplogbook.notebook;

import java.time.Instant;

// a mesma listagem para o estagiario e para o professor
record DeliveryResponse(int version, NotebookDeliveryStatus status, Instant deliveredAt, String sha256) {

    static DeliveryResponse from(NotebookDelivery delivery) {
        return new DeliveryResponse(delivery.getVersion(), delivery.getStatus(), delivery.getDeliveredAt(),
                delivery.getSha256());
    }
}
