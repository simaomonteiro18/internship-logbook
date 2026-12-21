package com.simaomonteiro.internshiplogbook.hours;

// a mesma resposta para "nao existe" e "nao e teu", para nao revelar que ids existem
class HourRegistryNotFoundException extends RuntimeException {

    HourRegistryNotFoundException() {
        super("Estágio ou registo de horas não encontrado.");
    }
}
