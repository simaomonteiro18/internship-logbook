package com.simaomonteiro.internshiplogbook.hours;

// dados incoerentes ou em falta: o pedido esta errado, seja qual for o estado do registo
public class InvalidHourRegistryException extends RuntimeException {

    InvalidHourRegistryException(String message) {
        super(message);
    }
}
