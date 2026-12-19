package com.simaomonteiro.internshiplogbook.tenant;

public class MissingTenantException extends IllegalStateException {

    MissingTenantException() {
        super("Sem escola na sessao: o acesso a dados de uma escola exige um JWT autenticado");
    }
}
