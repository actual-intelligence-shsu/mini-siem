\set ON_ERROR_STOP on
-- Read-only health report for before/after backup/restore acceptance.
SELECT label, total FROM (
    SELECT 'accounts' AS label, count(*) AS total FROM account
    UNION ALL SELECT 'alerts', count(*) FROM alert
    UNION ALL SELECT 'audit_entries', count(*) FROM audit_entry
    UNION ALL SELECT 'events', count(*) FROM event
    UNION ALL SELECT 'incidents', count(*) FROM incident
    UNION ALL SELECT 'incident_alert_links', count(*) FROM incident_alert
    UNION ALL SELECT 'incident_notes', count(*) FROM incident_note
    UNION ALL SELECT 'alert_event_links', count(*) FROM alert_event
    UNION ALL SELECT 'sources', count(*) FROM source
    UNION ALL SELECT 'users', count(*) FROM app_user
) counts ORDER BY label;

-- FK constraints should prevent these, but show the actual checks for AC-11.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM alert_event ae LEFT JOIN alert a USING (alert_id)
               LEFT JOIN event e USING (event_id)
               WHERE a.alert_id IS NULL OR e.event_id IS NULL)
       OR EXISTS (SELECT 1 FROM incident_alert ia LEFT JOIN incident i USING (incident_id)
                  LEFT JOIN alert a USING (alert_id)
                  WHERE i.incident_id IS NULL OR a.alert_id IS NULL)
       OR EXISTS (SELECT 1 FROM incident_note n LEFT JOIN incident i USING (incident_id)
                  WHERE i.incident_id IS NULL) THEN
        RAISE EXCEPTION 'Broken alert/incident relationships detected';
    END IF;
END $$;
SELECT 'PASS: alert/incident foreign-key relationships are consistent' AS result;
