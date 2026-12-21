package com.simaomonteiro.internshiplogbook.hours;

// o pedido podia ser valido, mas o estado atual do registo nao o permite
public class HourRegistryStateException extends RuntimeException {

    private final HourRegistryStatus status;

    HourRegistryStateException(String action, HourRegistryStatus status) {
        super("Não é possível " + action + " um registo no estado " + status + ".");
        this.status = status;
    }

    public HourRegistryStatus getStatus() {
        return status;
    }
}
