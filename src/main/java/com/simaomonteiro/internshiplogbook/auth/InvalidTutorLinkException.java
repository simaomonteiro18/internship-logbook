package com.simaomonteiro.internshiplogbook.auth;

// a mesma mensagem para link expirado, revogado ou inventado, para nao revelar que links existem
class InvalidTutorLinkException extends RuntimeException {

    InvalidTutorLinkException() {
        super("Link inválido ou expirado. Peça um link novo.");
    }
}
