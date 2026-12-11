-- V1: tables owned by workspace-service in its own database (workspace_db).
-- No foreign keys to access-api: that data lives in another database.
-- The link to an application is logical (application_id).

-- Idempotency: every handled ApplicationApproved event is recorded once.
-- The primary key makes a second insert of the same event_id impossible.
CREATE TABLE processed_event (
    event_id     UUID         PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    -- What happened when the event was handled
    outcome      VARCHAR(30)  NOT NULL
        CHECK (outcome IN ('CREATED', 'DUPLICATE_APPLICATION', 'EXPIRED_ON_ARRIVAL')),
    processed_at TIMESTAMPTZ  NOT NULL
);

-- One simulated analysis workspace per approved application.
CREATE TABLE workspace (
    id              UUID         PRIMARY KEY,
    -- UNIQUE: a new event for the same application never creates a second workspace
    application_id  UUID         NOT NULL UNIQUE,
    dataset_id      VARCHAR(50)  NOT NULL,
    -- PROVISIONED = created; EXPIRED = approval had already run out on arrival
    status          VARCHAR(20)  NOT NULL CHECK (status IN ('PROVISIONED', 'EXPIRED')),
    period_from     TIMESTAMPTZ  NOT NULL,
    period_to       TIMESTAMPTZ  NOT NULL,
    valid_until     TIMESTAMPTZ  NOT NULL,
    correlation_id  VARCHAR(100) NOT NULL,
    -- The event that created this workspace (traceability)
    source_event_id UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    -- Same period rules as access-api (defense in depth)
    CONSTRAINT ck_workspace_period CHECK (period_from < period_to),
    CONSTRAINT ck_workspace_validity CHECK (valid_until > period_from AND valid_until <= period_to)
);

-- Transactional outbox for WorkspaceReady events (same pattern as access-api).
CREATE TABLE outbox_event (
    id           UUID         PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    -- The application the event is about (also the Kafka message key)
    aggregate_id UUID         NOT NULL,
    payload      JSONB        NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    -- NULL until the event has been sent to Kafka
    published_at TIMESTAMPTZ
);

-- Small, fast index with only the events not yet published
CREATE INDEX ix_outbox_unpublished ON outbox_event (created_at) WHERE published_at IS NULL;
