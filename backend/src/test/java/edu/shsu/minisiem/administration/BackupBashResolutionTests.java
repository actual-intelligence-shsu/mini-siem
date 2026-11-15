package edu.shsu.minisiem.administration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BackupBashResolutionTests {
    @TempDir Path temp;

    @Test
    void windowsFindsGitBashInsteadOfWsl() throws Exception {
        Path bash = temp.resolve("Git/bin/bash.exe");
        Files.createDirectories(bash.getParent());
        Files.createFile(bash);

        String selected = BackupService.resolveBash("", "Windows 11", Map.of(
                "ProgramFiles", temp.toString(), "PATH", "C:\\Windows\\System32"));
        assertEquals(bash.toString(), selected);
    }

    @Test
    void configuredPathStillWorksForCustomInstallations() {
        assertEquals("D:/PortableGit/bin/bash.exe", BackupService.resolveBash(
                " D:/PortableGit/bin/bash.exe ", "Windows 11", Map.of()));
    }

    @Test
    void linuxUsesNormalBash() {
        assertEquals("bash", BackupService.resolveBash("", "Linux", Map.of()));
    }

    @Test
    void macOsIsNotMistakenForWindows() {
        assertEquals("bash", BackupService.resolveBash("", "Darwin", Map.of()));
    }

    @Test
    void missingWindowsGitExplainsWhatToConfigure() {
        var error = assertThrows(IllegalStateException.class,
                () -> BackupService.resolveBash("", "Windows 11", Map.of()));
        assertTrue(error.getMessage().contains("BACKUP_BASH_EXECUTABLE"));
    }
}
