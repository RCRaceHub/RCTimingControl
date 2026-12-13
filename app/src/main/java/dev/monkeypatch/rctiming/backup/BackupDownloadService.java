package dev.monkeypatch.rctiming.backup;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Hands a backup file to an admin who wants a copy off the laptop.
 * Called by {@code BackupController} on a request thread; it changes no data apart from the audit row, written on its
 * own after the file is known to be readable.
 *
 * <p>A backup is a full copy of the database: drivers' names, officials' password hashes, the audit log and the
 * RaceHub key. It is for admins only, and over plain HTTP it crosses the venue network in the clear unless the club
 * has switched on local HTTPS.
 */
@Service
public class BackupDownloadService {

    private final BackupService backups;
    private final AuditService audit;

    public BackupDownloadService(BackupService backups, AuditService audit) {
        this.backups = backups;
        this.audit = audit;
    }

    /**
     * The file of a listed backup, recording who asked for it. The row records the request: a connection that drops
     * part-way still leaves it.
     *
     * @throws EntityNotFoundException for a name that is not a listed backup, or for one
     *                                 that has just been tidied away (the API answers 404)
     * @throws BackupFailedException   if a configured backup folder is missing
     */
    public Path download(String name) {
        Path file = backups.fileOf(name);
        if (!Files.isReadable(file)) {
            throw new EntityNotFoundException("No backup named " + name);
        }
        audit.entry(CurrentOfficial.actor(), "BACKUP_DOWNLOADED").entity("backup", name)
                .summary("Downloaded the backup " + name).recordStandalone();
        return file;
    }
}
