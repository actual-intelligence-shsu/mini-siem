-- Our eight required rules exist on every new database. Source records and
-- application users are deliberately NOT seeded: that belongs to admin workflows.
-- Numeric settings are JSON numbers; the port list is a JSON array.
INSERT INTO rule (rule_id, name, default_severity) VALUES
    ('DET-01', 'Repeated failed logins', 'MEDIUM'),
    ('DET-02', 'MFA denial burst and later approval', 'MEDIUM'),
    ('DET-03', 'Inactive or terminated account activity', 'HIGH'),
    ('DET-04', 'Privileged access change', 'HIGH'),
    ('DET-05', 'External port scan', 'MEDIUM'),
    ('DET-06', 'Unapproved outbound port', 'MEDIUM'),
    ('DET-07', 'Distinct DNS subdomain burst', 'MEDIUM'),
    ('DET-08', 'Volume trend anomaly', 'LOW');

INSERT INTO rule_setting (rule_id, setting_name, value, revision) VALUES
    ('DET-01', 'min_failed_logins', '5'::jsonb, 1),
    ('DET-01', 'window_seconds', '600'::jsonb, 1),
    ('DET-02', 'min_denials', '3'::jsonb, 1),
    ('DET-02', 'window_seconds', '300'::jsonb, 1),
    ('DET-02', 'approval_lookahead_seconds', '300'::jsonb, 1),
    ('DET-05', 'min_denials', '10'::jsonb, 1),
    ('DET-05', 'min_distinct_ports', '5'::jsonb, 1),
    ('DET-05', 'window_seconds', '300'::jsonb, 1),
    -- Demonstration defaults :) might change these later
    ('DET-06', 'approved_outbound_ports', '[22,53,80,123,443]'::jsonb, 1),
    ('DET-07', 'min_distinct_subdomains', '25'::jsonb, 1),
    ('DET-07', 'window_seconds', '600'::jsonb, 1),
    ('DET-08', 'bucket_seconds', '3600'::jsonb, 1),
    ('DET-08', 'minimum_current_count', '10'::jsonb, 1),
    ('DET-08', 'minimum_ratio', '2'::jsonb, 1),
    ('DET-08', 'baseline_periods', '6'::jsonb, 1);
