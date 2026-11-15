package edu.shsu.minisiem.administration;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.springframework.stereotype.Service;
import edu.shsu.minisiem.administration.service.AuditService;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.file.Files;
import org.springframework.beans.factory.annotation.Value;
@Service 



public class BackupService {
 private final AuditService auditService;
private final JdbcTemplate jdbc;
private final String bashExecutable;
public BackupService(AuditService auditService, JdbcTemplate jdbc,
        @Value("${backup.bash-executable:bash}") String bashExecutable) {
        this.auditService = auditService;
        this.jdbc = jdbc;
        this.bashExecutable = bashExecutable; //ran into a key issue of when I was building the process builder it continuously looked for the wsl bash and didn't find it
        //So, I set an environment variable to point to my local bash location. I ran out of braincells before thinking up a different solution
}
public record BackupResult(long jobId, String status, String fileId, String checksum) {}
    public BackupResult backup(long userId, String username){
        // Implement backup logic here
        Long jobId = jdbc.queryForObject("""
            INSERT INTO backup_job (actor_user_id, operation, status) VALUES (?, 'BACKUP', 'RUNNING') 
            RETURNING job_id
            """, Long.class, userId);
        String fileId;
        String checkSum;
        try{
        Path repoRoot = Path.of("..").toAbsolutePath().normalize();
        
        ProcessBuilder processBuilder = new ProcessBuilder(bashExecutable, "scripts/db-backup.sh");
        processBuilder.directory(repoRoot.toFile());
        processBuilder.redirectErrorStream(true);

        Process process = processBuilder.start();
        String output = new String(
            process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
             int exitCode = process.waitFor();
             if (exitCode != 0) {
            throw new IllegalStateException("Backup process failed with exit code: " + exitCode);
        }
        
        
        fileId = output.lines()
            .filter(line -> line.startsWith("Backup: "))
            .map(line -> line.substring("Backup: ".length()).trim())
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Backup path missing from script output"));
        String checksumFile = output.lines()
            .filter(line -> line.startsWith("Checksum: "))
            .map(line -> line.substring("Checksum: ".length()).trim())
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Checksum missing from script output"));
        Path checksumPath = repoRoot.resolve(checksumFile);
        String checksumLine = Files.readString(checksumPath, StandardCharsets.UTF_8).strip();
         checkSum = checksumLine.split("\\s+", 2)[0];

        if (!checkSum.matches("[0-9a-f]{64}")) {
            throw new IllegalStateException("Checksum file does not contain a valid SHA-256 checksum");
        }
    }catch (IOException | InterruptedException | IllegalStateException failure) {
    jdbc.update("""
            UPDATE backup_job
            SET status = 'FAILED', finished_at = CURRENT_TIMESTAMP, error = ?
            WHERE job_id = ?
            """, failure.getMessage(), jobId);

    auditService.logAction(
            userId, username, "BACKUP", "BACKUP_JOB",
            jobId.toString(), OffsetDateTime.now(), "FAILURE", null);

    if (failure instanceof InterruptedException) {
        Thread.currentThread().interrupt();
    }
    throw new IllegalStateException("Backup failed", failure);
}
        
   
        jdbc.update("""
            UPDATE backup_job
            SET status = 'SUCCEEDED', finished_at = CURRENT_TIMESTAMP, file_id = ?, checksum = ?, error = NULL WHERE job_id = ?
            """, fileId, checkSum, jobId);
        auditService.logAction(userId, username, "BACKUP","BACKUP_JOB",jobId.toString(), OffsetDateTime.now(), "SUCCESS", null);

        return new BackupResult(jobId, "SUCCEEDED", fileId, checkSum);
    }

}