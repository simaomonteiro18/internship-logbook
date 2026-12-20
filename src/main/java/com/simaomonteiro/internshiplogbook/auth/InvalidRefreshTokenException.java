package com.simaomonteiro.internshiplogbook.auth;

class InvalidRefreshTokenException extends RuntimeException {

    InvalidRefreshTokenException() {
        super("Sessão inválida ou expirada. Inicie sessão novamente.");
    }
}
