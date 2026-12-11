-- V2: requested access period, decision metadata and transactional decision audit.
-- Keep V1 unchanged because Flyway has already applied it.

-- Existing submissions may have no period; never invent historical dates.
-- The new Java request contract will require both timestamps for new submissions.
ALTER TABLE access_application
    ADD COLUMN period_from TIMESTAMPTZ,
    ADD COLUMN period_to TIMESTAMPTZ,
    ADD COLUMN decided_at TIMESTAMPTZ,
    ADD COLUMN decision_reason TEXT;

-- Both period boundaries must exist together and form a non-empty interval.
-- Explicit null checks avoid SQL CHECK accepting an unknown result.
ALTER TABLE access_application
    ADD CONSTRAINT ck_application_period CHECK (
        (period_from IS NULL AND period_to IS NULL)
        OR (period_from IS NOT NULL AND period_to IS NOT NULL
            AND period_from < period_to)
    ),
    -- An expiry is allowed only within the requested access interval.
    ADD CONSTRAINT ck_application_expiry CHECK (
        valid_until IS NULL
        OR (period_from IS NOT NULL AND period_to IS NOT NULL
            AND valid_until > period_from AND valid_until <= period_to)
    ),
    -- The database also guards separation of duties and a meaningful reason.
    ADD CONSTRAINT ck_application_decision_actor CHECK (
        decided_by IS NULL
        OR (length(btrim(decided_by)) > 0 AND decided_by <> researcher_sub)
    ),
    ADD CONSTRAINT ck_application_decision_reason CHECK (
        decision_reason IS NULL
        OR length(btrim(decision_reason)) BETWEEN 1 AND 1000
    ),
    -- A submitted application has no decision; only approval grants validity.
    ADD CONSTRAINT ck_application_decision_state CHECK (
        (status = 'SUBMITTED' AND decided_by IS NULL AND decided_at IS NULL
            AND decision_reason IS NULL AND valid_until IS NULL)
        OR (status = 'APPROVED' AND decided_by IS NOT NULL AND decided_at IS NOT NULL
            AND decision_reason IS NOT NULL AND valid_until IS NOT NULL
            AND period_from IS NOT NULL AND period_to IS NOT NULL)
        OR (status = 'REJECTED' AND decided_by IS NOT NULL AND decided_at IS NOT NULL
            AND decision_reason IS NOT NULL AND valid_until IS NULL)
    );

-- Store the authoritative decision audit in the application's own database.
-- Java will insert the audit and outbox row in the same transaction as the decision.
CREATE TABLE application_audit (
    id              UUID         PRIMARY KEY,
    application_id  UUID         NOT NULL REFERENCES access_application (id),
    actor_sub       VARCHAR(100) NOT NULL CHECK (length(btrim(actor_sub)) > 0),
    action          VARCHAR(20)  NOT NULL CHECK (action IN ('APPROVED', 'REJECTED')),
    previous_status VARCHAR(20)  NOT NULL CHECK (previous_status = 'SUBMITTED'),
    new_status      VARCHAR(20)  NOT NULL CHECK (new_status = action),
    reason          TEXT         NOT NULL CHECK (length(btrim(reason)) BETWEEN 1 AND 1000),
    created_at      TIMESTAMPTZ  NOT NULL,
    -- M3 permits only one terminal decision per application.
    CONSTRAINT uq_application_audit_decision UNIQUE (application_id)
);

-- Support a stable queue order without scanning already decided applications.
CREATE INDEX ix_application_pending
    ON access_application (created_at, id) WHERE status = 'SUBMITTED';
