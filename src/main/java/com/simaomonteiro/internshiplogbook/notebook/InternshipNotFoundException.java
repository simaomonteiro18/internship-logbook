package com.simaomonteiro.internshiplogbook.notebook;

// a mesma resposta para "nao existe" e "nao e teu", para nao revelar que ids existem
class InternshipNotFoundException extends RuntimeException {

    InternshipNotFoundException() {
        super("Estágio não encontrado.");
    }
}
