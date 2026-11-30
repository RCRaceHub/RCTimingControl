package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.SponsorOrderRequest;
import dev.monkeypatch.rctiming.api.admin.dto.SponsorRequest;
import dev.monkeypatch.rctiming.api.boards.dto.SponsorDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.sponsor.Sponsor;
import dev.monkeypatch.rctiming.domain.sponsor.SponsorAdminService;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * The sponsor endpoints an event and an overlay theme share. A subclass supplies the base path, which must end in
 * {@code /{ownerId}/sponsors}, its service and the class-level access rule ({@code @RaceControlStaff}); the routes
 * below are inherited. Reads are open to ADMIN, RACE_DIRECTOR and REFEREE; every change is ADMIN or RACE_DIRECTOR and
 * audited. A bad name or logo answers 400 and a missing owner or sponsor 404.
 *
 * @param <S> the kind of sponsor
 */
public abstract class AbstractSponsorController<S extends Sponsor> {

    private final SponsorAdminService<S> service;

    protected AbstractSponsorController(SponsorAdminService<S> service) {
        this.service = service;
    }

    /** The owner's sponsors in display order. {@code GET}; read only. */
    @GetMapping
    public List<SponsorDto> list(@PathVariable("ownerId") long ownerId) {
        return dtos(service.list(ownerId));
    }

    /** Adds a sponsor at the end. {@code POST}; ADMIN or RACE_DIRECTOR; 201; 400. Audited. */
    @Audited("audit_log")
    @PostMapping
    @DirectorOrAdmin
    @ResponseStatus(HttpStatus.CREATED)
    public SponsorDto create(@PathVariable("ownerId") long ownerId, @RequestBody @Valid SponsorRequest request) {
        return SponsorDto.from(service.create(CurrentOfficial.actor(), ownerId, request.name()));
    }

    /** Renames a sponsor. {@code PUT /{id}}; ADMIN or RACE_DIRECTOR; 400; 404. Audited. */
    @Audited("audit_log")
    @PutMapping("/{id}")
    @DirectorOrAdmin
    public SponsorDto rename(@PathVariable("ownerId") long ownerId, @PathVariable("id") long id,
                             @RequestBody @Valid SponsorRequest request) {
        return SponsorDto.from(service.rename(CurrentOfficial.actor(), ownerId, id, request.name()));
    }

    /** Sets the display order. {@code PUT /order}; ADMIN or RACE_DIRECTOR; 404 for an id of another owner. Audited. */
    @Audited("audit_log")
    @PutMapping("/order")
    @DirectorOrAdmin
    public List<SponsorDto> reorder(@PathVariable("ownerId") long ownerId, @RequestBody SponsorOrderRequest request) {
        return dtos(service.reorder(CurrentOfficial.actor(), ownerId,
                request.ids() == null ? List.of() : request.ids()));
    }

    /** Removes a sponsor. {@code DELETE /{id}}; ADMIN or RACE_DIRECTOR; 204; 404. Audited. */
    @Audited("audit_log")
    @DeleteMapping("/{id}")
    @DirectorOrAdmin
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("ownerId") long ownerId, @PathVariable("id") long id) {
        service.delete(CurrentOfficial.actor(), ownerId, id);
    }

    /**
     * Replaces a sponsor's logo. {@code PUT /{id}/logo} as multipart form data with a {@code file} part; ADMIN or
     * RACE_DIRECTOR; 400 for a missing, oversized or unsupported file; 404. Audited.
     */
    @Audited("audit_log")
    @PutMapping(value = "/{id}/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @DirectorOrAdmin
    public SponsorDto uploadLogo(@PathVariable("ownerId") long ownerId, @PathVariable("id") long id,
                                 @RequestPart("file") MultipartFile file) {
        return SponsorDto.from(service.uploadLogo(CurrentOfficial.actor(), ownerId, id, file));
    }

    private static List<SponsorDto> dtos(List<? extends Sponsor> sponsors) {
        return sponsors.stream().map(SponsorDto::from).toList();
    }
}
