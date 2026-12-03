package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.BackupsDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.backup.BackupFile;
import dev.monkeypatch.rctiming.backup.BackupService;
import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.experimental.ExperimentalSettingsService;
import dev.monkeypatch.rctiming.security.AdminOnly;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Database backups for the admin page (#22): list them, and take one now. Under {@code /api/v1/admin/backups};
 * ADMIN only.
 */
@RestController
@RequestMapping("/api/v1/admin/backups")
@AdminOnly
public class BackupController {

    private final BackupService backupService;
    private final AuditService audit;
    private final ExperimentalSettingsService experiments;

    public BackupController(BackupService backupService, AuditService audit, ExperimentalSettingsService experiments) {
        this.backupService = backupService;
        this.audit = audit;
        this.experiments = experiments;
    }

    /** The backups on disk and where they are kept. {@code GET}; read only. */
    @GetMapping
    public BackupsDto list() {
        return new BackupsDto(backupService.directory().toAbsolutePath().toString(), backupService.list());
    }

    /**
     * A backup changes no data, so its row is written on its own after the file exists. Only the ones an official
     * asks for are recorded; the nightly and end-of-day backups name nobody. {@code POST}; answers 201 with the
     * file; 500 if the backup fails.
     */
    @Audited("audit_log")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BackupFile backupNow() {
        BackupFile file = backupService.backup("manual");
        audit.entry(CurrentOfficial.actor(), "BACKUP_TAKEN").entity("backup", file.name())
                .summary("Took a backup now: " + file.name())
                .after(file).recordStandalone();
        return file;
    }

    /**
     * Downloads one backup as a file, to keep a copy off the laptop (experimental switch {@code backupDownload}; 404
     * while it is off). The database holds drivers' names, so who took the copy is recorded in the audit log, like a
     * backup taken by hand. {@code GET}; answers 404 for a name that is not a listed backup.
     */
    @GetMapping("/{name}/download")
    public ResponseEntity<Resource> download(@PathVariable String name) {
        if (!experiments.isOn("backupDownload")) {
            throw new EntityNotFoundException("Backup download is not switched on");
        }
        Resource file = new FileSystemResource(backupService.fileOf(name));
        audit.entry(CurrentOfficial.actor(), "BACKUP_DOWNLOADED").entity("backup", name)
                .summary("Downloaded the backup " + name).recordStandalone();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(file);
    }
}
