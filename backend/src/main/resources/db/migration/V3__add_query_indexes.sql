-- Our main search paths in docs/system-design.md section 5.3.
-- Primary keys and UNIQUE constraints already create their own indexes,
CREATE INDEX idx_event_occurred_at ON event (occurred_at DESC);
CREATE INDEX idx_event_source_time ON event (source_id, occurred_at DESC);
CREATE INDEX idx_event_account_time ON event (account_id, occurred_at DESC);
CREATE INDEX idx_event_account_key_time ON event (account_key, occurred_at DESC);
CREATE INDEX idx_event_host_time ON event (host, occurred_at DESC);
CREATE INDEX idx_event_src_ip_time ON event (src_ip, occurred_at DESC);
CREATE INDEX idx_event_base_domain_src_time ON event (base_domain, src_ip, occurred_at DESC);
CREATE INDEX idx_event_category_time ON event (category, occurred_at DESC);
CREATE INDEX idx_event_batch ON event (batch_id);
CREATE INDEX idx_alert_status_severity_time ON alert (status, severity, created_at DESC);
CREATE INDEX idx_alert_entity_time ON alert (entity_key, created_at DESC);
CREATE INDEX idx_alert_event_event ON alert_event (event_id);
CREATE INDEX idx_incident_status_updated ON incident (status, updated_at DESC);
CREATE INDEX idx_incident_alert_alert ON incident_alert (alert_id);
CREATE INDEX idx_incident_note_incident_time ON incident_note (incident_id, created_at DESC);
CREATE INDEX idx_audit_entry_time ON audit_entry (occurred_at DESC);
CREATE INDEX idx_audit_entry_actor_time ON audit_entry (actor_user_id, occurred_at DESC);
CREATE INDEX idx_import_batch_source_time ON import_batch (source_id, created_at DESC);
