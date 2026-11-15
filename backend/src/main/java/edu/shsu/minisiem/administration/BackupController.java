package edu.shsu.minisiem.administration;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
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

    @PostMapping
    public ResponseEntity<BackupService.BackupResult> createBackup(@AuthenticationPrincipal UserPrincipal principal) {
       var result = backupService.backup(principal.userId(), principal.username());
       return ResponseEntity.ok(result);
    }
}
    