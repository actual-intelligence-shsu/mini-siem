-- Plz run against a migrated local database only!! All sample records roll back!
-- Just stick to doing what's in the docs plz and nothing can go wrong!!
\set ON_ERROR_STOP on
BEGIN;

DO $$
DECLARE
    test_user bigint;
    test_source bigint;
    wrong_source bigint;
    test_account bigint;
    other_account bigint;
    test_revision bigint;
    other_revision bigint;
    test_batch bigint;
    test_event bigint;
    test_alert bigint;
    test_incident bigint;
    changed integer;
BEGIN
    IF (SELECT count(*) FROM rule) <> 8 THEN
        RAISE EXCEPTION 'Expected all eight seeded detection rules';
    END IF;
    IF (SELECT count(*) FROM flyway_schema_history WHERE success) <> 4 THEN
        RAISE EXCEPTION 'Expected four applied Flyway migrations';
    END IF;

    INSERT INTO app_user(username, role) VALUES ('_db_smoke_admin', 'ADMIN') RETURNING user_id INTO test_user;
    INSERT INTO user_credential(user_id, password_hash)
    VALUES (test_user, 'SMOKE_TEST_ONLY_NOT_A_REAL_PASSWORD_HASH');
    INSERT INTO source(name, category) VALUES ('_db_smoke_iam', 'IAM') RETURNING source_id INTO test_source;
    INSERT INTO source(name, category) VALUES ('_db_smoke_dns', 'DNS') RETURNING source_id INTO wrong_source;
    INSERT INTO account(account_key) VALUES ('_db_smoke_account') RETURNING account_id INTO test_account;
    INSERT INTO account(account_key) VALUES ('_db_smoke_other') RETURNING account_id INTO other_account;
    INSERT INTO account_context_revision(account_id, revision_no, status, effective_at)
    VALUES (test_account, 1, 'ACTIVE', CURRENT_TIMESTAMP) RETURNING revision_id INTO test_revision;
    INSERT INTO account_context_revision(account_id, revision_no, status, effective_at)
    VALUES (other_account, 1, 'INACTIVE', CURRENT_TIMESTAMP) RETURNING revision_id INTO other_revision;
    INSERT INTO import_batch(source_id, uploaded_by, status)
    VALUES (test_source, test_user, 'PROCESSING') RETURNING batch_id INTO test_batch;

    INSERT INTO event(batch_id, source_id, account_id, context_revision_id, account_key,
                      occurred_at, time_quality, category, event_type, outcome, raw_json, fingerprint)
    VALUES (test_batch, test_source, test_account, test_revision, '_db_smoke_account',
            CURRENT_TIMESTAMP, 'ORIGINAL', 'IAM', 'LOGIN', 'FAILURE', '{"test":true}', repeat('a',64))
    RETURNING event_id INTO test_event;

    -- Same source+original record cannot create a second event/alert.
    BEGIN
        INSERT INTO event(batch_id,source_id,occurred_at,time_quality,category,event_type,outcome,raw_json,fingerprint)
        VALUES (test_batch,test_source,CURRENT_TIMESTAMP,'ORIGINAL','IAM','LOGIN','FAILURE','{}',repeat('a',64));
        RAISE EXCEPTION 'Duplicate event unexpectedly accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;

    -- A batch and its events must always use the same Source.
    BEGIN
        INSERT INTO event(batch_id,source_id,occurred_at,time_quality,category,event_type,outcome,raw_json,fingerprint)
        VALUES (test_batch,wrong_source,CURRENT_TIMESTAMP,'ORIGINAL','DNS','QUERY','SUCCESS','{}',repeat('b',64));
        RAISE EXCEPTION 'Source mismatch unexpectedly accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;

    -- An event must not reference context belonging to another account!
    BEGIN
        INSERT INTO event(batch_id,source_id,account_id,context_revision_id,occurred_at,time_quality,
                          category,event_type,outcome,raw_json,fingerprint)
        VALUES (test_batch,test_source,test_account,other_revision,CURRENT_TIMESTAMP,'ORIGINAL',
                'IAM','LOGIN','SUCCESS','{}',repeat('c',64));
        RAISE EXCEPTION 'Context mismatch unexpectedly accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;

    INSERT INTO alert(rule_id,severity,status,reason,entity_key,match_key,metrics_json,settings_snapshot)
    VALUES ('DET-01','MEDIUM','NEW','Five failed logins','_db_smoke_account','smoke-test-match',
            '{"count":5}', '{"min_failed_logins":5}') RETURNING alert_id INTO test_alert;
    INSERT INTO alert_event(alert_id, event_id) VALUES(test_alert, test_event);
    INSERT INTO incident(title,severity,created_by)
    VALUES('Smoke test incident','MEDIUM',test_user) RETURNING incident_id INTO test_incident;
    INSERT INTO incident_alert(incident_id,alert_id) VALUES(test_incident,test_alert);
    INSERT INTO incident_note(incident_id,author_id,body) VALUES(test_incident,test_user,'Test note');
    INSERT INTO audit_entry(actor_user_id,actor_name_at_time,action,target_type,target_id,outcome)
    VALUES(test_user,'_db_smoke_admin','INCIDENT_CREATE','INCIDENT',test_incident::text,'SUCCESS');
    INSERT INTO backup_job(actor_user_id,operation,status) VALUES(test_user,'BACKUP','PENDING');

    -- Optimistic locking: a client with a stale version changes zero rows.
    UPDATE incident SET title='Updated', row_version=row_version+1
    WHERE incident_id=test_incident AND row_version=1;
    GET DIAGNOSTICS changed = ROW_COUNT;
    IF changed <> 1 THEN RAISE EXCEPTION 'First versioned update failed'; END IF;
    UPDATE incident SET title='Stale update', row_version=row_version+1
    WHERE incident_id=test_incident AND row_version=1;
    GET DIAGNOSTICS changed = ROW_COUNT;
    IF changed <> 0 THEN RAISE EXCEPTION 'Stale update should affect zero rows'; END IF;

    BEGIN
        UPDATE incident SET status='CLOSED' WHERE incident_id=test_incident;
        RAISE EXCEPTION 'Closed incident without resolution unexpectedly accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    UPDATE incident SET status='CLOSED',resolution='Reviewed and closed', row_version=row_version+1
    WHERE incident_id=test_incident;

    BEGIN
        UPDATE alert SET status='DISMISSED' WHERE alert_id=test_alert;
        RAISE EXCEPTION 'Dismissed alert without reason unexpectedly accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    UPDATE alert SET status='DISMISSED',disposition_reason='False positive',row_version=row_version+1
    WHERE alert_id=test_alert;

    BEGIN
        UPDATE event SET outcome='SUCCESS' WHERE event_id=test_event;
        RAISE EXCEPTION 'Historical event update unexpectedly accepted';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM NOT LIKE 'Historical records%' THEN RAISE; END IF;
    END;

    BEGIN
        DELETE FROM app_user WHERE user_id=test_user;
        RAISE EXCEPTION 'Deleting referenced user unexpectedly accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;

    IF (SELECT count(*) FROM alert_event WHERE alert_id=test_alert) <> 1 THEN
        RAISE EXCEPTION 'Missing alert evidence relationship';
    END IF;
    RAISE NOTICE 'PASS: schema, seeds, relationships, constraints, immutability, and versioned writes';
END;
$$;

ROLLBACK;
SELECT 'PASS: Smoke test rolled back all sample records' AS result;
