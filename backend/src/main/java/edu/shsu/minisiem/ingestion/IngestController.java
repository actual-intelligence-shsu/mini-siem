package edu.shsu.minisiem.ingestion;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/** Upload entry point. The access module must provide an authenticated ADMIN principal. */
@RestController
@RequestMapping("/api/v1/admin")
public class IngestController {
    private final IngestService service;

    public IngestController(IngestService service) {
        this.service = service;
    }

    @PostMapping(value = "/ingest", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public IngestSummary ingest(@RequestParam("sourceId") long sourceId, @RequestParam("file") MultipartFile file,
                                HttpServletRequest request) throws IOException {
        if (request.getUserPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to upload events");
        }
        if (!request.isUserInRole("ADMIN")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator role required");
        }
        if (sourceId <= 0 || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a source and a nonempty JSONL file");
        }
        return service.ingest(sourceId, request.getUserPrincipal().getName(), file.getInputStream());
    }
}
