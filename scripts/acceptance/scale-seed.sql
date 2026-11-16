\set ON_ERROR_STOP on
-- PERF-01: database-scale synthetic data for query and relationship testing!
-- Use a disposable, migrated test database after operator confirmation<3 ty
BEGIN;
DO $guard$
BEGIN
  IF EXISTS (SELECT 1 FROM source WHERE name = '_ac_scale_iam')
      OR EXISTS (SELECT 1 FROM app_user WHERE username = '_ac_scale_user') THEN
    RAISE EXCEPTION 'Acceptance scale fixture already present: refuse a duplicate load';
  END IF;
END $guard$;

INSERT INTO app_user(username, role, active)
VALUES ('_ac_scale_user', 'ANALYST', false);
INSERT INTO source(name, category)
VALUES ('_ac_scale_iam', 'IAM');
INSERT INTO import_batch(source_id, uploaded_by, status, counts, finished_at)
SELECT s.source_id, u.user_id, 'COMPLETED', '{"accepted":100000,"synthetic_sql_seed":true}'::jsonb,
       CURRENT_TIMESTAMP
FROM source s CROSS JOIN app_user u
WHERE s.name='_ac_scale_iam' AND u.username='_ac_scale_user';

-- Rows with valid schema/relationships/fingerprints, for pagination and query-load testing.
-- The PERF-02 ingestion/detection timing uses the separate real HTTP import.
INSERT INTO event(batch_id, source_id, account_key, occurred_at, time_quality,
                  category, event_type, outcome, host, src_ip, raw_json, fingerprint)
SELECT b.batch_id, b.source_id,
       'perf-user-' || (g.n % 317),
       CURRENT_TIMESTAMP - interval '6 days' + (g.n % 86400) * interval '1 second',
       'ORIGINAL', 'IAM', 'LOGIN', 'SUCCESS',
       'perf-host-' || lpad((g.n % 20)::text, 2, '0'),
       ('10.20.' || (g.n % 100) || '.' || ((g.n % 250) + 1))::inet,
       jsonb_build_object('acceptance_fixture', true, 'seq', g.n),
       md5('acceptance-event:' || g.n) || md5('acceptance-event-secondary:' || g.n)
FROM import_batch b
JOIN source s ON s.source_id=b.source_id
CROSS JOIN generate_series(1,100000) AS g(n)
WHERE s.name = '_ac_scale_iam';

INSERT INTO alert(rule_id, severity, status, reason, entity_key, match_key,
                  created_at, metrics_json, settings_snapshot)
SELECT ('DET-0' || ((g.n % 8) + 1)),
       CASE WHEN g.n % 4 = 0 THEN 'CRITICAL'
            WHEN g.n % 4 = 1 THEN 'HIGH'
            WHEN g.n % 4 = 2 THEN 'MEDIUM' ELSE 'LOW' END,
       CASE WHEN g.n % 3 = 0 THEN 'RESOLVED' ELSE 'NEW' END,
       'Synthetic benchmark alert from SQL fixture',
       'perf-user-' || (g.n % 317),
       '_ac_scale_alert_' || g.n,
       CURRENT_TIMESTAMP - interval '6 days' + (g.n % 86400) * interval '1 second',
       jsonb_build_object('synthetic_sql_seed', true, 'seq', g.n),
       '{}'::jsonb
FROM generate_series(1,2000) AS g(n);

-- Attach evidence to every synthetic alert. Fingerprints are unique per source!
INSERT INTO alert_event(alert_id, event_id)
SELECT a.alert_id, e.event_id
FROM generate_series(1,2000) AS g(n)
JOIN alert a ON a.match_key = '_ac_scale_alert_' || g.n
JOIN source s ON s.name = '_ac_scale_iam'
JOIN event e ON e.source_id = s.source_id
   AND e.fingerprint = md5('acceptance-event:' || g.n) || md5('acceptance-event-secondary:' || g.n);

INSERT INTO incident(title, description, severity, status, created_by, resolution)
SELECT '_ac_scale_case_' || g.n,
       'Synthetic benchmark incident from SQL fixture',
       'MEDIUM',
       CASE WHEN g.n % 4 = 0 THEN 'CLOSED' ELSE 'OPEN' END,
       u.user_id,
       CASE WHEN g.n % 4 = 0 THEN 'Synthetic benchmark resolution' ELSE NULL END
FROM generate_series(1,100) AS g(n)
CROSS JOIN app_user u
WHERE u.username = '_ac_scale_user';

INSERT INTO incident_alert(incident_id, alert_id)
SELECT i.incident_id, a.alert_id
FROM generate_series(1,100) AS g(n)
JOIN incident i ON i.title = '_ac_scale_case_' || g.n
JOIN alert a ON a.match_key = '_ac_scale_alert_' || g.n;

INSERT INTO incident_note(incident_id, author_id, body)
SELECT i.incident_id, u.user_id, 'Synthetic load test note'
FROM incident i CROSS JOIN app_user u
WHERE i.title LIKE '\_ac\_scale\_case\_%' ESCAPE '\' AND u.username = '_ac_scale_user';

DO $verify$
DECLARE e bigint; a bigint; c bigint; ae bigint; ia bigint;
BEGIN
  SELECT count(*) INTO e FROM event WHERE source_id =
    (SELECT source_id FROM source WHERE name = '_ac_scale_iam');
  SELECT count(*) INTO a FROM alert WHERE match_key LIKE '\_ac\_scale\_alert\_%' ESCAPE '\';
  SELECT count(*) INTO c FROM incident WHERE title LIKE '\_ac\_scale\_case\_%' ESCAPE '\';
  SELECT count(*) INTO ae FROM alert_event WHERE alert_id IN
    (SELECT alert_id FROM alert WHERE match_key LIKE '\_ac\_scale\_alert\_%' ESCAPE '\');
  SELECT count(*) INTO ia FROM incident_alert WHERE incident_id IN
    (SELECT incident_id FROM incident WHERE title LIKE '\_ac\_scale\_case\_%' ESCAPE '\');
  IF e <> 100000 OR a <> 2000 OR c <> 100 OR ae <> 2000 OR ia <> 100 THEN
    RAISE EXCEPTION 'Scale load incomplete: event %, alert %, incident %, alert_evidence %, incident_links %', e,a,c,ae,ia;
  END IF;
  RAISE NOTICE 'PASS scale seed: events=100000 alerts=2000 incidents=100 evidence=2000 links=100';
END $verify$;
COMMIT;
