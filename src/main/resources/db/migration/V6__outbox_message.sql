CREATE TABLE outbox_message (
    id              UUID          PRIMARY KEY,
    tenant_id       BIGINT        NOT NULL REFERENCES school (id),
    type            VARCHAR(40)   NOT NULL,
    -- so ids e textos que nao sao segredo: o link do tutor e criado no envio, e o destinatario lido nessa altura
    payload         JSONB         NOT NULL,
    status          VARCHAR(20)   NOT NULL,
    attempts        INTEGER       NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ   NOT NULL,
    last_error      VARCHAR(1000),
    created_at      TIMESTAMPTZ   NOT NULL,
    sent_at         TIMESTAMPTZ,
    CONSTRAINT ck_outbox_message_type CHECK (type IN ('TUTOR_LINK', 'REGISTRY_REJECTED', 'REGISTRY_REVERSED')),
    CONSTRAINT ck_outbox_message_status CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT ck_outbox_message_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_outbox_message_payload_object CHECK (jsonb_typeof(payload) = 'object')
);

CREATE INDEX idx_outbox_message_pending ON outbox_message (next_attempt_at) WHERE status = 'PENDING';

-- o pedido de link novo procura a ultima linha TUTOR_LINK do tutor
CREATE INDEX idx_outbox_message_tutor_link
    ON outbox_message (tenant_id, ((payload ->> 'tutorId')::BIGINT), created_at)
    WHERE type = 'TUTOR_LINK';
