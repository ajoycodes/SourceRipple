-- A short label and summary for each change, written by a language model from the changed sections.
CREATE TABLE change_assessments (
    change_event_id uuid         PRIMARY KEY REFERENCES change_events (id) ON DELETE CASCADE,
    status          varchar(20)  NOT NULL,
    label           varchar(20),
    summary         varchar(200),
    model           varchar(100),
    attempts        integer      NOT NULL DEFAULT 0,
    claimed_until   timestamptz,
    updated_at      timestamptz  NOT NULL,
    CONSTRAINT ck_change_assessments_status CHECK (status IN ('PENDING', 'DONE', 'FAILED')),
    CONSTRAINT ck_change_assessments_label CHECK (label IN ('BREAKING', 'BEHAVIOUR_CHANGE', 'COSMETIC')),
    CONSTRAINT ck_change_assessments_done CHECK ((status = 'DONE') = (label IS NOT NULL AND summary IS NOT NULL)),
    CONSTRAINT ck_change_assessments_attempts CHECK (attempts >= 0)
);

CREATE INDEX ix_change_assessments_pending ON change_assessments (updated_at) WHERE status = 'PENDING';
