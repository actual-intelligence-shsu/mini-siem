package edu.shsu.minisiem.ingestion;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.security.Principal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class IngestControllerTests {
    private final IngestService service = mock(IngestService.class);
    private final IngestController controller = new IngestController(service);
    private final MockMultipartFile file = new MockMultipartFile("file", "events.jsonl", "application/x-ndjson", "{}\n".getBytes());

    @Test
    void anonymousUploadIsRejected() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.ingest(1L, file, new MockHttpServletRequest()));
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
        assertEquals(summary, controller.ingest(1L, file, request));
        verify(service).ingest(eq(1L), eq("admin"), any());
    }

    @Test
    void analystUploadIsRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setUserPrincipal((Principal) () -> "analyst");
        request.addUserRole("ANALYST");
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.ingest(1L, file, request));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(service);
    }
}
