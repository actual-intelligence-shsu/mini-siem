-- Past security records and snapshots must not be silently rewritten!!! >:(
-- Ordinary retention can still DELETE records in documented dependency order
CREATE FUNCTION reject_history_update() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Historical records in % cannot be edited; insert a new record instead', TG_TABLE_NAME;
END;
$$;

CREATE TRIGGER immutable_event BEFORE UPDATE ON event
    FOR EACH ROW EXECUTE FUNCTION reject_history_update();
CREATE TRIGGER immutable_context_revision BEFORE UPDATE ON account_context_revision
    FOR EACH ROW EXECUTE FUNCTION reject_history_update();
CREATE TRIGGER immutable_rule_setting BEFORE UPDATE ON rule_setting
    FOR EACH ROW EXECUTE FUNCTION reject_history_update();
CREATE TRIGGER immutable_incident_note BEFORE UPDATE ON incident_note
    FOR EACH ROW EXECUTE FUNCTION reject_history_update();
CREATE TRIGGER immutable_audit_entry BEFORE UPDATE ON audit_entry
    FOR EACH ROW EXECUTE FUNCTION reject_history_update();
CREATE TRIGGER immutable_alert_event BEFORE UPDATE ON alert_event
    FOR EACH ROW EXECUTE FUNCTION reject_history_update();
