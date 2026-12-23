package com.simaomonteiro.internshiplogbook.auth;

// sem @NotBlank: um token em falta tem a mesma resposta que um token inventado
record TutorLinkRequest(String token) {

    boolean hasToken() {
        return token != null && !token.isBlank();
    }

    @Override
    public String toString() {
        return "TutorLinkRequest[token=***]";
    }
}
