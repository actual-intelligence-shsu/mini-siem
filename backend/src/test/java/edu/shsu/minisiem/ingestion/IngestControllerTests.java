package edu.shsu.minisiem.ingestion;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.security.Principal;
import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class IngestControllerTests {
    private final IngestService service = mock(IngestService.class);
    private final AuditService auditService = mock(AuditService.class);
    private final IngestController controller = new IngestController(service, auditService, new JsonMapper());
    private final MockMultipartFile file = new MockMultipartFile("file", "events.jsonl", "application/x-ndjson", "{}\n".getBytes());

    @Test
    void anonymousUploadIsRejected() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.ingest(1L, file, new MockHttpServletRequest(), null));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test
    void administratorUploadUsesAuthenticatedUsername() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setUserPrincipal((Principal) () -> "admin");
        request.addUserRole("ADMIN");
        IngestSummary summary = new IngestSummary(7L, 1, 0, 0, 0, "PENDING", java.util.List.of());
        when(service.ingest(eq(1L), eq("admin"), any())).thenReturn(summary);
        assertEquals(summary, controller.ingest(1L, file, request, new UserPrincipal(12L, "admin", "ADMIN", true)));
        verify(service).ingest(eq(1L), eq("admin"), any());
        verify(auditService).logAction(eq(12L), eq("admin"), eq("IMPORT_EVENTS"),
                eq("IMPORT_BATCH"), eq("7"), isNull(), eq("SUCCESS"), anyString());
    }

    @Test
    void analystUploadIsRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setUserPrincipal((Principal) () -> "analyst");
        request.addUserRole("ANALYST");
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.ingest(1L, file, request, null));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(service);
    }
}
