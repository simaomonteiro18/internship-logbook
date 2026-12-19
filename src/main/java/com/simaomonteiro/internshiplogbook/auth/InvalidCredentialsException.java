package com.simaomonteiro.internshiplogbook.auth;

class InvalidCredentialsException extends RuntimeException {

    InvalidCredentialsException() {
        super("Email ou palavra-passe inválidos");
    }
}
