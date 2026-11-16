\set ON_ERROR_STOP on
-- Synthetic, non-credential test fixture for a FRESH, isolated AC-11 rehearsal DB ONLY!! :3
DO $fixture$
DECLARE
    v_user bigint;
    v_source bigint;
    v_batch bigint;
    v_event bigint;
    v_alert bigint;
    v_incident bigint;
    v_account bigint;
BEGIN
    INSERT INTO app_user(username, role, active)
      VALUES ('_ac11_fixture_operator', 'ADMIN', false) RETURNING user_id INTO v_user;
    INSERT INTO user_credential(user_id, password_hash)
      VALUES (v_user, 'FAKE_AC11_HASH_NOT_VALID_FOR_LOGIN');
    INSERT INTO source(name, category)
      VALUES ('_ac11_source_before_backup', 'IAM') RETURNING source_id INTO v_source;
    INSERT INTO account(account_key)
      VALUES ('_ac11_employee') RETURNING account_id INTO v_account;
    INSERT INTO account_context_revision(account_id, revision_no, status, effective_at)
      VALUES (v_account, 1, 'ACTIVE', '2026-11-01T00:00:00Z');
    INSERT INTO import_batch(source_id, uploaded_by, status, counts, finished_at)
      VALUES (v_source, v_user, 'COMPLETED', '{"accepted":1}'::jsonb, CURRENT_TIMESTAMP)
      RETURNING batch_id INTO v_batch;
    INSERT INTO event(batch_id, source_id, account_id, account_key,
                      occurred_at, time_quality, category, event_type, outcome,
                      raw_json, fingerprint)
      VALUES (v_batch, v_source, v_account, '_ac11_employee',
              '2026-11-15T00:00:00Z', 'ORIGINAL', 'IAM', 'LOGIN', 'FAILURE',
              '{"synthetic":"ac11_restore"}'::jsonb, repeat('a',64))
      RETURNING event_id INTO v_event;
    INSERT INTO alert(rule_id, severity, reason, entity_key, match_key)
      VALUES ('DET-01', 'MEDIUM', 'AC11 synthetic alert', '_ac11_employee', '_ac11_alert_1')
      RETURNING alert_id INTO v_alert;
    INSERT INTO alert_event(alert_id, event_id) VALUES (v_alert, v_event);
    INSERT INTO incident(title, description, severity, created_by)
      VALUES ('_ac11_case_before_backup', 'Synthetic restoration evidence', 'MEDIUM', v_user)
      RETURNING incident_id INTO v_incident;
    INSERT INTO incident_alert(incident_id, alert_id) VALUES (v_incident, v_alert);
    INSERT INTO incident_note(incident_id, author_id, body)
      VALUES (v_incident, v_user, 'This note must survive restoring the backup.');
    INSERT INTO audit_entry(actor_user_id, actor_name_at_time, action, target_type, target_id, outcome)
      VALUES (v_user, '_ac11_fixture_operator', 'AC11_FIXTURE', 'INCIDENT', v_incident::text, 'SUCCESS');
END $fixture$;
