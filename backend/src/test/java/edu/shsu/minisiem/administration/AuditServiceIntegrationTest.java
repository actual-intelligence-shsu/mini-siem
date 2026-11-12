package edu.shsu.minisiem.administration;

import edu.shsu.minisiem.access.AppUser;
import edu.shsu.minisiem.administration.model.AuditEntry;
import edu.shsu.minisiem.administration.repository.AuditRepository;
import edu.shsu.minisiem.administration.service.AuditService;
import edu.shsu.minisiem.access.AppUserStorage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
public class AuditServiceIntegrationTest {

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        // Force PostgreSQL to bypass the local certificate file requirement during tests
        registry.add("spring.datasource.url", () -> "jdbc:postgresql://localhost:5432/minisiem?sslmode=prefer");
    }

    @Autowired
    private AuditService auditService;

    @Autowired
    private AuditRepository auditRepository;

    @Autowired
    private AppUserStorage userRepository;

    @Test
    public void testLogActionSuccessfullySavesAuditEntry() {
        // Given
        AppUser testUser = new AppUser("admin_user", "ADMIN");
        testUser = userRepository.save(testUser);
        userRepository.flush();
        long actorUserId = testUser.getUserId();
        String actorUsername = "admin_user";
        String action = "CONFIG_UPDATE";
        String targetType = "RuleSetting";
        String targetId = "DET-01";
        OffsetDateTime occurredAt =  OffsetDateTime.now();
        String outcome = "SUCCESS";
        String detailsJson = "{\"setting\": \"threshold\", \"value\": 5}";

        // When (Use this when creating new audit log)
        auditService.logAction(actorUserId, actorUsername, action, targetType, targetId, occurredAt, outcome, detailsJson);

        // Then (used to gather the logs)
        var entries = auditRepository.findAll();
        assertThat(entries).isNotEmpty();
        //get the individual entry
        AuditEntry savedEntry = entries.get(entries.size() - 1);

        //Confirming the information is correct
        assertThat(savedEntry.getActorNameAtTime()).isEqualTo(actorUsername);
        assertThat(savedEntry.getAction()).isEqualTo(action);
        assertThat(savedEntry.getTargetType()).isEqualTo(targetType);
        assertThat(savedEntry.getTargetId()).isEqualTo(targetId);
        assertThat(savedEntry.getOccurredAt()).isEqualTo(occurredAt);
        assertThat(savedEntry.getOutcome()).isEqualTo(outcome);
        assertThat(savedEntry.getDetailsJson()).isEqualTo(detailsJson);
    }
}
