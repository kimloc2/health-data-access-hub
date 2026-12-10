-- V1: tables for the walking skeleton (dataset, access_application, outbox_event)
-- Flyway runs this file once at startup and records it in flyway_schema_history

-- Datasets that researchers can apply for; "spoke" is the source system
CREATE TABLE dataset (
    id    VARCHAR(50)  PRIMARY KEY,
    name  VARCHAR(200) NOT NULL,
    spoke VARCHAR(100) NOT NULL
);

-- An application for access to one dataset, submitted by one researcher
CREATE TABLE access_application (
    id             UUID         PRIMARY KEY,
    -- Foreign key: the dataset must exist
    dataset_id     VARCHAR(50)  NOT NULL REFERENCES dataset (id),
    -- The researcher's user id ("sub" claim from the Keycloak token)
    researcher_sub VARCHAR(100) NOT NULL,
    purpose        TEXT         NOT NULL,
    -- Only these three statuses are allowed
    status         VARCHAR(20)  NOT NULL CHECK (status IN ('SUBMITTED', 'APPROVED', 'REJECTED')),
    -- Filled in later when a case officer decides
    decided_by     VARCHAR(100),
    valid_until    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL
);

-- Fast lookup of "my applications" for a researcher
CREATE INDEX ix_application_researcher ON access_application (researcher_sub);

-- Transactional outbox: events are saved here in the same transaction as the data,
-- and a background job publishes them to Kafka afterwards
CREATE TABLE outbox_event (
    id           UUID         PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    -- The application the event is about (also used as Kafka message key)
    aggregate_id UUID         NOT NULL,
    payload      JSONB        NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL,
    -- NULL until the event has been sent to Kafka
    published_at TIMESTAMPTZ
);

-- Small, fast index that only contains events not yet published
CREATE INDEX ix_outbox_unpublished ON outbox_event (created_at) WHERE published_at IS NULL;

-- Two fictive, pseudonymised datasets from two different spokes
INSERT INTO dataset (id, name, spoke) VALUES
    ('LAB-2025', 'Laboratory results 2025 (pseudonymised)', 'regional-lab'),
    ('MED-2025', 'Prescriptions 2025 (pseudonymised)', 'prescription-register');
