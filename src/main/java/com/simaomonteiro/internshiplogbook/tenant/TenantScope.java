package com.simaomonteiro.internshiplogbook.tenant;

import java.util.Optional;
import java.util.function.Supplier;

// a escola de quem corre sem pedido nem JWT: os jobs agendados (decisao 1). ScopedValue e nao ThreadLocal: a escola so
// existe dentro do lambda e nao fica esquecida na thread do scheduler para a linha seguinte
public final class TenantScope {

    private static final ScopedValue<Long> TENANT = ScopedValue.newInstance();

    private TenantScope() {
    }

    public static <T> T call(long tenantId, Supplier<T> action) {
        return ScopedValue.where(TENANT, tenantId).call(action::get);
    }

    public static void run(long tenantId, Runnable action) {
        ScopedValue.where(TENANT, tenantId).run(action);
    }

    static Optional<Long> current() {
        return TENANT.isBound() ? Optional.of(TENANT.get()) : Optional.empty();
    }
}
