package edu.shsu.minisiem.administration;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import edu.shsu.minisiem.access.UserPrincipal;
import org.springframework.http.ResponseEntity;

@RestController 
@RequestMapping("/api/v1/admin/backup")

public class BackupController {


    private final BackupService backupService;
    
    public BackupController(BackupService backupService) {
        this.backupService = backupService;
    }

    // List saved backup files
    @GetMapping
    public List<BackupService.StoredBackup> listBackups() {
        return backupService.listBackups();
    }

    // Create a backup with an optional name
    @PostMapping
    public ResponseEntity<BackupService.BackupResult> createBackup(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody(required = false) BackupRequest request) {
       var result = backupService.backup(principal.userId(), principal.username(), request == null ? null : request.name());
       return ResponseEntity.ok(result);
    }

    public record BackupRequest(String name) {}
}
