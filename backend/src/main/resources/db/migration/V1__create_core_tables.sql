-- Mini-SIEM logical data model, based on Lia's sql file and our docs/system-design.md section 5.1.
-- IDs and timestamps are owned by PostgreSQL. Foreign keys restrict ordinary deletion.
-- Business services must audit changes and enforce optimistic row_version checks!!!
-- HUGE thank you to Lia for all the work you put in here.

CREATE TABLE app_user (
    user_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    username varchar(100) NOT NULL UNIQUE,
    role varchar(25) NOT NULL CHECK (role IN ('ADMIN', 'ANALYST')),
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
    CHECK (length(btrim(username)) > 0)
);

CREATE TABLE user_credential (
    user_id bigint PRIMARY KEY REFERENCES app_user(user_id) ON DELETE RESTRICT,
    password_hash varchar(255) NOT NULL,
    hash_updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (length(btrim(password_hash)) > 0)
);

CREATE TABLE source (
    source_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name varchar(100) NOT NULL UNIQUE,
    category varchar(50) NOT NULL,
    enabled boolean NOT NULL DEFAULT true,
    CHECK (length(btrim(name)) > 0),
    CHECK (length(btrim(category)) > 0)
);

CREATE TABLE account (
    account_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_key varchar(150) NOT NULL UNIQUE,
    row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
    CHECK (length(btrim(account_key)) > 0)
);

-- Revisions are immutable. Insert the next revision and increment account.row_version
-- together in a transaction, rather than overwriting historical context.
CREATE TABLE account_context_revision (
    revision_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_id bigint NOT NULL REFERENCES account(account_id) ON DELETE RESTRICT,
    revision_no integer NOT NULL CHECK (revision_no > 0),
    status varchar(25) NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE', 'TERMINATED', 'UNKNOWN')),
    department varchar(100),
    privileged boolean NOT NULL DEFAULT false,
    effective_at timestamptz NOT NULL,
    recorded_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (account_id, revision_no),
    -- Enables the event FK to verify its account and context revision belong together.
    UNIQUE (revision_id, account_id)
);

CREATE TABLE import_batch (
    batch_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_id bigint NOT NULL REFERENCES source(source_id) ON DELETE RESTRICT,
    uploaded_by bigint NOT NULL REFERENCES app_user(user_id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at timestamptz,
    counts jsonb NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(counts) = 'object'),
    status varchar(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED')),
    UNIQUE (batch_id, source_id),
    CHECK (finished_at IS NULL OR finished_at >= created_at)
);

CREATE TABLE rejected_record (
    rejected_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    batch_id bigint NOT NULL REFERENCES import_batch(batch_id) ON DELETE RESTRICT,
    row_number integer NOT NULL CHECK (row_number > 0),
    reason text NOT NULL CHECK (length(btrim(reason)) > 0),
    raw_payload text,
    UNIQUE (batch_id, row_number)
);

CREATE TABLE event (
    event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    batch_id bigint NOT NULL,
    source_id bigint NOT NULL REFERENCES source(source_id) ON DELETE RESTRICT,
    account_id bigint REFERENCES account(account_id) ON DELETE RESTRICT,
    context_revision_id bigint,
    -- Immutable account identifier from input, including when no account row exists.
    account_key varchar(150),
    occurred_at timestamptz,
    time_quality varchar(15) NOT NULL
        CHECK (time_quality IN ('ORIGINAL', 'SUBSTITUTED', 'UNKNOWN')),
    received_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    category varchar(50) NOT NULL,
    event_type varchar(100) NOT NULL,
    outcome varchar(50) NOT NULL,
    host varchar(255),
    src_ip inet,
    dst_ip inet,
    dst_port integer CHECK (dst_port BETWEEN 0 AND 65535),
    domain varchar(255),
    base_domain varchar(255),
    raw_json jsonb NOT NULL CHECK (jsonb_typeof(raw_json) = 'object'),
    fingerprint varchar(64) NOT NULL CHECK (fingerprint ~ '^[0-9a-f]{64}$'),
    UNIQUE (source_id, fingerprint),
    FOREIGN KEY (batch_id, source_id)
        REFERENCES import_batch(batch_id, source_id) ON DELETE RESTRICT,
    FOREIGN KEY (context_revision_id, account_id)
        REFERENCES account_context_revision(revision_id, account_id) ON DELETE RESTRICT,
    CHECK (context_revision_id IS NULL OR account_id IS NOT NULL),
    CHECK ((time_quality = 'UNKNOWN' AND occurred_at IS NULL)
        OR (time_quality IN ('ORIGINAL', 'SUBSTITUTED') AND occurred_at IS NOT NULL)),
    CHECK (length(btrim(category)) > 0),
    CHECK (length(btrim(event_type)) > 0),
    CHECK (length(btrim(outcome)) > 0)
);

CREATE TABLE rule (
    rule_id varchar(10) PRIMARY KEY,
    name varchar(150) NOT NULL,
    default_severity varchar(10) NOT NULL
        CHECK (default_severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    enabled boolean NOT NULL DEFAULT true
);

-- Each edit is an INSERT of a new revision. Never rewrite prior settings.
CREATE TABLE rule_setting (
    rule_id varchar(10) NOT NULL REFERENCES rule(rule_id) ON DELETE RESTRICT,
    setting_name varchar(100) NOT NULL,
    value jsonb NOT NULL,
    revision integer NOT NULL CHECK (revision > 0),
    PRIMARY KEY (rule_id, setting_name, revision),
    CHECK (length(btrim(setting_name)) > 0)
);

CREATE TABLE alert (
    alert_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    rule_id varchar(10) NOT NULL REFERENCES rule(rule_id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    severity varchar(10) NOT NULL CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    status varchar(20) NOT NULL DEFAULT 'NEW'
        CHECK (status IN ('NEW', 'IN_REVIEW', 'ESCALATED', 'RESOLVED', 'DISMISSED')),
    reason text NOT NULL CHECK (length(btrim(reason)) > 0),
    disposition_reason text,
    window_start timestamptz,
    window_end timestamptz,
    metrics_json jsonb NOT NULL DEFAULT '{}'::jsonb
        CHECK (jsonb_typeof(metrics_json) = 'object'),
    settings_snapshot jsonb NOT NULL DEFAULT '{}'::jsonb
        CHECK (jsonb_typeof(settings_snapshot) = 'object'),
    entity_key varchar(255) NOT NULL,
    match_key varchar(128) NOT NULL UNIQUE,
    row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
    CHECK (window_start IS NULL OR window_end IS NULL OR window_start <= window_end),
    CHECK (status <> 'DISMISSED' OR length(btrim(coalesce(disposition_reason, ''))) > 0),
    CHECK (length(btrim(entity_key)) > 0),
    CHECK (length(btrim(match_key)) > 0)
);

CREATE TABLE alert_event (
    alert_id bigint NOT NULL REFERENCES alert(alert_id) ON DELETE RESTRICT,
    event_id bigint NOT NULL REFERENCES event(event_id) ON DELETE RESTRICT,
    PRIMARY KEY (alert_id, event_id)
);

CREATE TABLE incident (
    incident_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    title varchar(200) NOT NULL CHECK (length(btrim(title)) > 0),
    description text,
    severity varchar(10) NOT NULL CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    status varchar(25) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'INVESTIGATING', 'CONTAINED_MONITORED', 'CLOSED')),
    owner_id bigint REFERENCES app_user(user_id) ON DELETE RESTRICT,
    created_by bigint NOT NULL REFERENCES app_user(user_id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolution text,
    row_version integer NOT NULL DEFAULT 1 CHECK (row_version > 0),
    CHECK (status <> 'CLOSED' OR length(btrim(coalesce(resolution, ''))) > 0)
);

CREATE TABLE incident_alert (
    incident_id bigint NOT NULL REFERENCES incident(incident_id) ON DELETE RESTRICT,
    alert_id bigint NOT NULL REFERENCES alert(alert_id) ON DELETE RESTRICT,
    PRIMARY KEY (incident_id, alert_id)
);

CREATE TABLE incident_note (
    note_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    incident_id bigint NOT NULL REFERENCES incident(incident_id) ON DELETE RESTRICT,
    author_id bigint NOT NULL REFERENCES app_user(user_id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    body text NOT NULL CHECK (length(btrim(body)) > 0)
);

CREATE TABLE audit_entry (
    audit_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id bigint REFERENCES app_user(user_id) ON DELETE RESTRICT,
    actor_name_at_time varchar(100) NOT NULL
        CHECK (length(btrim(actor_name_at_time)) > 0),
    action varchar(100) NOT NULL CHECK (length(btrim(action)) > 0),
    target_type varchar(100) NOT NULL,
    target_id varchar(100) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    outcome varchar(20) NOT NULL CHECK (outcome IN ('SUCCESS', 'FAILURE')),
    details_json jsonb CHECK (details_json IS NULL OR jsonb_typeof(details_json) = 'object')
);

CREATE TABLE backup_job (
    job_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_user_id bigint NOT NULL REFERENCES app_user(user_id) ON DELETE RESTRICT,
    operation varchar(10) NOT NULL DEFAULT 'BACKUP'
        CHECK (operation IN ('BACKUP', 'RESTORE')),
    status varchar(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    file_id varchar(260),
    checksum varchar(64) CHECK (checksum IS NULL OR checksum ~ '^[0-9a-f]{64}$'),
    started_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at timestamptz,
    error text,
    CHECK (finished_at IS NULL OR finished_at >= started_at)
);
