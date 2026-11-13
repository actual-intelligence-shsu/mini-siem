package edu.shsu.minisiem.detection;

import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Admin-only by the existing /api/v1/admin/** security policy. */
@RestController
@RequestMapping("/api/v1/admin/detections")
public class DetectionAdminController {
    private final DetectionEngine engine;
    private final RuleSettingsService settings;
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final JsonMapper json;

    public DetectionAdminController(DetectionEngine engine, RuleSettingsService settings,
                                    JdbcTemplate jdbc, AuditService audit, JsonMapper json) {
        this.engine = engine;
        this.settings = settings;
        this.jdbc = jdbc;
        this.audit = audit;
        this.json = json;
    }

    public record RuleView(String ruleId, String name, String defaultSeverity,
                           boolean enabled, Map<String, Object> settings,
                           Map<String, Integer> settingRevisions) { }
    public record SettingUpdate(JsonNode value) { }
    public record EnabledUpdate(boolean enabled) { }
    public record SettingResult(String ruleId, String setting, int revision) { }
    public record RunResult(long batchId, int alertsCreated) { }

    @GetMapping("/rules")
    public List<RuleView> rules() {
        var configs = engine.configurations();
        return jdbc.query("SELECT rule_id, name FROM rule ORDER BY rule_id", (rs, index) -> {
            var config = configs.get(rs.getString("rule_id"));
            return new RuleView(rs.getString("rule_id"), rs.getString("name"),
                    config.severity(), config.enabled(), config.values(), config.revisions());
        });
    }

    @PutMapping("/rules/{ruleId}/settings/{setting}")
    public SettingResult set(@PathVariable String ruleId, @PathVariable String setting,
                             @RequestBody SettingUpdate update,
                             @AuthenticationPrincipal UserPrincipal actor) {
        int revision = settings.revise(ruleId, setting, update == null ? null : update.value());
        audit.logAction(actor.userId(), actor.username(), "RULE_SETTING_CHANGE", "RULE",
                ruleId, null, "SUCCESS", json.writeValueAsString(Map.of("setting", setting,
                        "revision", revision)));
        return new SettingResult(ruleId, setting, revision);
    }

    @PutMapping("/rules/{ruleId}/enabled")
    public RuleView toggle(@PathVariable String ruleId, @RequestBody EnabledUpdate update,
                           @AuthenticationPrincipal UserPrincipal actor) {
        settings.toggle(ruleId, update.enabled());
        audit.logAction(actor.userId(), actor.username(), "RULE_ENABLED_CHANGE", "RULE", ruleId,
                null, "SUCCESS", json.writeValueAsString(Map.of("enabled", update.enabled())));
        return rules().stream().filter(rule -> rule.ruleId().equals(ruleId)).findFirst().orElseThrow();
    }

    @PostMapping("/batches/{batchId}/run")
    public RunResult runAgain(@PathVariable long batchId,
                              @AuthenticationPrincipal UserPrincipal actor) {
        int alerts = engine.runBatch(batchId);
        audit.logAction(actor.userId(), actor.username(), "RERUN_DETECTIONS", "IMPORT_BATCH",
                Long.toString(batchId), null, "SUCCESS",
                json.writeValueAsString(Map.of("alertsCreated", alerts)));
        return new RunResult(batchId, alerts);
    }
}
