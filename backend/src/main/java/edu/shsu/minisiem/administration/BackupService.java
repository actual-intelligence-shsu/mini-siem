package edu.shsu.minisiem.administration;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.LinkOption;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import edu.shsu.minisiem.administration.service.AuditService;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.file.Files;
import org.springframework.beans.factory.annotation.Value;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
@Service 



public class BackupService {
    private static final String SAFE_LABEL = "[A-Za-z0-9][A-Za-z0-9_-]{0,39}";
    private static final Pattern BACKUP_FILENAME =
            Pattern.compile("mini-siem-[0-9]{8}T[0-9]{6}Z(?:-" + SAFE_LABEL + ")?\\.dump");
 private final AuditService auditService;
private final JdbcTemplate jdbc;
private final String bashExecutable;
public BackupService(AuditService auditService, JdbcTemplate jdbc,
        @Value("${backup.bash-executable:}") String bashExecutable) {
        this.auditService = auditService;
        this.jdbc = jdbc;
        this.bashExecutable = bashExecutable; //ran into a key issue of when I was building the process builder it continuously looked for the wsl bash and didn't find it
        //So, I set an environment variable to point to my local bash location. I ran out of braincells before thinking up a different solution
}
public record BackupResult(long jobId, String status, String fileId, String checksum) {}
    public record StoredBackup(String filename) {}

    // Discover and sort saved backup files
    public List<StoredBackup> listBackups() {
        Path directory = repositoryRoot().resolve("backups");
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) return List.of();
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("Backup storage is not a directory");
        }

        try (var entries = Files.list(directory)) {
            return entries
                    .filter(path -> BACKUP_FILENAME.matcher(path.getFileName().toString()).matches())
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                            && Files.isRegularFile(path.resolveSibling(path.getFileName() + ".sha256"),
                                    LinkOption.NOFOLLOW_LINKS))
                    .map(path -> path.getFileName().toString())
                    .sorted(Comparator.reverseOrder())
                    .map(StoredBackup::new)
                    .toList();
        } catch (IOException error) {
            throw new IllegalStateException("Could not list stored backups", error);
        }
    }

    private static Path repositoryRoot() {
        return Path.of("..").toAbsolutePath().normalize();
    }

    public BackupResult backup(long userId, String username) {
        return backup(userId, username, null);
    }

    // Run a backup and record its job status and audit outcome
    public BackupResult backup(long userId, String username, String name) {
        String label = name == null ? "" : name.strip().replaceAll(" +", "-");
        if (!label.isEmpty() && !label.matches(SAFE_LABEL)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid backup name");
        }
        // Implement backup logic here
        Long jobId = jdbc.queryForObject("""
            INSERT INTO backup_job (actor_user_id, operation, status) VALUES (?, 'BACKUP', 'RUNNING') 
            RETURNING job_id
            """, Long.class, userId);
        String fileId;
        String checkSum;
        try{
        Path repoRoot = repositoryRoot();
        
        // Java starts the existing backup script and reads its output, the script does the database dump rather than duplicating that work here :)
        List<String> command = new ArrayList<>(List.of(
                resolveBash(bashExecutable, System.getProperty("os.name"), System.getenv()), "scripts/db-backup.sh"));
        if (!label.isEmpty()) command.add(label);
        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.directory(repoRoot.toFile());
        processBuilder.redirectErrorStream(true);

        Process process = processBuilder.start();
        String output = new String(
            process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
             int exitCode = process.waitFor();
             if (exitCode != 0) {
            // Keep the script's actual error so a bad Bash path isn't a mystery.
            String detail = output.strip();
            if (detail.length() > 600) detail = detail.substring(detail.length() - 600);
            throw new IllegalStateException("Backup script exited " + exitCode + ": "
                    + (detail.isEmpty() ? "no output" : detail));
        }
        
        
        // The script prints the dump and checksum paths. read the checksum from its sidecar file before recording the finished job.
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


    /** It turns out that on windows, plain "bash" may launch WSL instead of Git for Windows :') oops! */
    static String resolveBash(String configured, String osName, Map<String, String> env) {
        if (configured != null && !configured.isBlank()) return configured.strip();
        if (!osName.toLowerCase(Locale.ROOT).startsWith("windows")) return "bash";

        List<Path> candidates = new ArrayList<>();
        addGitBash(candidates, env.get("ProgramFiles"), "Git/bin/bash.exe");
        addGitBash(candidates, env.get("PROGRAMFILES"), "Git/bin/bash.exe");
        addGitBash(candidates, env.get("ProgramFiles(x86)"), "Git/bin/bash.exe");
        addGitBash(candidates, env.get("LOCALAPPDATA"), "Programs/Git/bin/bash.exe");
        addGitBash(candidates, env.get("LocalAppData"), "Programs/Git/bin/bash.exe");

        // Portable Git installs may have their bin directory on PATH!
        for (String entry : env.getOrDefault("PATH", "").split(";")) {
            if (entry.toLowerCase(Locale.ROOT).contains("git") && !entry.isBlank()) {
                candidates.add(Path.of(entry).resolve("bash.exe"));
            }
        }
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) return candidate.toString();
        }
        throw new IllegalStateException("Git Bash was not found. Install Git for Windows or set "
                + "BACKUP_BASH_EXECUTABLE to Git's bash.exe path in your local .env file.");
    }

    private static void addGitBash(List<Path> candidates, String directory, String suffix) {
        if (directory != null && !directory.isBlank()) {
            candidates.add(Path.of(directory).resolve(suffix));
        }
    }
}
