-- a marca de um job ja feito numa escola, num periodo. A UNIQUE e o que impede duas execucoes seguidas de repetirem
-- o trabalho; o advisory lock so impede execucoes em simultaneo
CREATE TABLE job_run (
    job          VARCHAR(40) NOT NULL,
    period_start DATE        NOT NULL,
    tenant_id    BIGINT      NOT NULL REFERENCES school (id),
    completed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_job_run_job_period_tenant UNIQUE (job, period_start, tenant_id),
    CONSTRAINT ck_job_run_job CHECK (job IN ('REMINDERS'))
);
