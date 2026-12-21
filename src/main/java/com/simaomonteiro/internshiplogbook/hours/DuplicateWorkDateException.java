package com.simaomonteiro.internshiplogbook.hours;

class DuplicateWorkDateException extends RuntimeException {

    DuplicateWorkDateException() {
        super("Já existe um registo de horas para este dia.");
    }
}
