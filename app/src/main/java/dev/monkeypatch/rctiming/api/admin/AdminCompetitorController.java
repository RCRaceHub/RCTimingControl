package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.CategoriesRequest;
import dev.monkeypatch.rctiming.api.admin.dto.MergeRequest;
import dev.monkeypatch.rctiming.api.admin.dto.NameVisibilityRequest;
import dev.monkeypatch.rctiming.api.admin.dto.SpeechPreviewRequest;
import dev.monkeypatch.rctiming.api.admin.dto.SpokenNameRequest;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.club.ClubProfileService;
import dev.monkeypatch.rctiming.domain.competitor.Competitor;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorAnonymiseService;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorCategoryService;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorMergeService;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorNameVisibilityService;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorService;
import dev.monkeypatch.rctiming.infrastructure.tts.PiperTtsClient;
import dev.monkeypatch.rctiming.query.competitor.CompetitorChangeDto;
import dev.monkeypatch.rctiming.query.competitor.CompetitorDataExportService;
import dev.monkeypatch.rctiming.query.competitor.CompetitorDuplicateGroupDto;
import dev.monkeypatch.rctiming.query.competitor.CompetitorQueryService;
import dev.monkeypatch.rctiming.query.competitor.CompetitorSummaryDto;
import dev.monkeypatch.rctiming.query.competitor.CompetitorTransponderDto;
import dev.monkeypatch.rctiming.api.admin.dto.AddCompetitorTransponderRequest;
import dev.monkeypatch.rctiming.api.admin.dto.KnownTransponderDto;
import dev.monkeypatch.rctiming.api.admin.dto.UpdateCompetitorTransponderRequest;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorTransponder;
import dev.monkeypatch.rctiming.domain.competitor.CompetitorTransponderService;
import dev.monkeypatch.rctiming.security.AdminOnly;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import dev.monkeypatch.rctiming.security.RaceControlStaff;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Competitors under {@code /api/v1/admin/competitors}: the list, duplicate review and merge, how a name is said and
 * shown, and the privacy tools (a person's data export and anonymising). Open to ADMIN, RACE_DIRECTOR and REFEREE;
 * the review, merge and privacy endpoints are narrowed to ADMIN, and the name visibility to ADMIN or RACE_DIRECTOR.
 * Competitors have no login: they come from the RaceHub import or walk-ins. Changes are recorded in the audit log.
 */
@RestController
@RequestMapping("/api/v1/admin/competitors")
@RaceControlStaff
public class AdminCompetitorController {

    private final CompetitorQueryService competitorQueryService;
    private final CompetitorService competitorService;
    private final CompetitorMergeService mergeService;
    private final CompetitorNameVisibilityService nameVisibilityService;
    private final CompetitorCategoryService categoryService;
    private final CompetitorAnonymiseService anonymiseService;
    private final CompetitorDataExportService exportService;
    private final ClubProfileService clubProfileService;
    private final PiperTtsClient piperClient;
    private final CompetitorTransponderService transponderService;

    public AdminCompetitorController(CompetitorQueryService competitorQueryService,
                                     CompetitorService competitorService,
                                     CompetitorMergeService mergeService,
                                     CompetitorNameVisibilityService nameVisibilityService,
                                     CompetitorCategoryService categoryService,
                                     CompetitorAnonymiseService anonymiseService,
                                     CompetitorDataExportService exportService,
                                     ClubProfileService clubProfileService,
                                     PiperTtsClient piperClient,
                                     CompetitorTransponderService transponderService) {
        this.competitorQueryService = competitorQueryService;
        this.competitorService = competitorService;
        this.mergeService = mergeService;
        this.nameVisibilityService = nameVisibilityService;
        this.categoryService = categoryService;
        this.anonymiseService = anonymiseService;
        this.exportService = exportService;
        this.clubProfileService = clubProfileService;
        this.piperClient = piperClient;
        this.transponderService = transponderService;
    }

    /** Every competitor with how their name is said and shown. {@code GET}; read only. */
    @GetMapping
    public List<CompetitorSummaryDto> listCompetitors() {
        return competitorQueryService.listAll();
    }

    /**
     * The transponder numbers from the competitor's most recent entry, to prefill the add-entry form. {@code GET};
     * read only; ADMIN, RACE_DIRECTOR or REFEREE. All four are null when they have never been entered.
     */
    @GetMapping("/{id}/last-transponders")
    public CompetitorTransponderDto lastTransponders(@PathVariable Long id) {
        return competitorQueryService.lastTransponders(id);
    }

    /**
     * Every transponder number the competitor has been linked to, most recently seen first, in use or not (#1177).
     * {@code GET /{id}/transponders}; read only; ADMIN, RACE_DIRECTOR or REFEREE. 404 for an unknown competitor.
     */
    @GetMapping("/{id}/transponders")
    public List<KnownTransponderDto> transponders(@PathVariable Long id) {
        return toDtos(transponderService.list(id));
    }

    /**
     * Adds a number to the competitor's list by hand, or brings back one marked no longer in use (#1177).
     * {@code POST /{id}/transponders}; ADMIN or RACE_DIRECTOR. Answers with the list as saved. 404 for an unknown
     * competitor, 400 for a blank number. It does not change any entry. Audited.
     */
    @Audited("audit_log")
    @PostMapping("/{id}/transponders")
    @DirectorOrAdmin
    public List<KnownTransponderDto> addTransponder(@PathVariable Long id,
                                                         @Valid @RequestBody AddCompetitorTransponderRequest body) {
        return toDtos(transponderService.add(id, body.transponderNumber(), body.label()));
    }

    /**
     * Marks a number in use or no longer in use, or sets its label (#1177). {@code PUT /{id}/transponders/{number}};
     * ADMIN or RACE_DIRECTOR. Answers with the list as saved. 404 if the competitor has no such number. A number no
     * longer in use stays in the history but is not used to name cars. Audited.
     */
    @Audited("audit_log")
    @PutMapping("/{id}/transponders/{number}")
    @DirectorOrAdmin
    public List<KnownTransponderDto> updateTransponder(@PathVariable Long id, @PathVariable String number,
                                                            @Valid @RequestBody UpdateCompetitorTransponderRequest body) {
        List<CompetitorTransponder> saved = null;
        if (body.label() != null) {
            saved = transponderService.setLabel(id, number, body.label());
        }
        if (body.active() != null) {
            saved = transponderService.setActive(id, number, body.active());
        }
        return toDtos(saved != null ? saved : transponderService.list(id));
    }

    private static List<KnownTransponderDto> toDtos(List<CompetitorTransponder> list) {
        return list.stream().map(KnownTransponderDto::from).toList();
    }

    /**
     * Competitors that may be one person entered twice, for an admin to review (#123).
     * {@code GET /possible-duplicates}; ADMIN.
     */
    @GetMapping("/possible-duplicates")
    @AdminOnly
    public List<CompetitorDuplicateGroupDto> possibleDuplicates() {
        return competitorQueryService.listPossibleDuplicates();
    }

    /**
     * What merging {@code duplicateId} into {@code keepId} would move, and whether it can go ahead (#123).
     * {@code GET /merge-preview}; ADMIN. Changes nothing; the preview lists any {@code blockers}.
     */
    @GetMapping("/merge-preview")
    @AdminOnly
    public CompetitorMergeService.Preview mergePreview(@RequestParam Long keepId, @RequestParam Long duplicateId) {
        return mergeService.preview(keepId, duplicateId);
    }

    /**
     * Moves the duplicate's entries onto the kept competitor and deletes the duplicate, in one
     * transaction (#123). 409 with the reasons when they can't be merged. {@code POST /merge}; ADMIN. Audited.
     */
    @Audited("audit_log")
    @PostMapping("/merge")
    @AdminOnly
    public CompetitorMergeService.Result merge(@Valid @RequestBody MergeRequest body) {
        return mergeService.merge(body.keepId(), body.duplicateId(), CurrentOfficial.id());
    }

    /**
     * Everything held about one competitor, as a JSON download, for a request to see a person's data (#263). Admin
     * only; each export is recorded in the audit log. {@code GET /{id}/personal-data}, sent as an attachment that
     * browsers must not cache.
     */
    @GetMapping("/{id}/personal-data")
    @AdminOnly
    public ResponseEntity<Map<String, Object>> personalData(@PathVariable Long id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"competitor-" + id + ".json\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.APPLICATION_JSON)
                .body(exportService.export(id, CurrentOfficial.id()));
    }

    /**
     * Removes the competitor's name and identifiers everywhere RCTC keeps them, keeping results and standings (#263).
     * Cannot be undone. 409 while the competitor is in a race that is on the grid, running or stopped.
     * {@code POST /{id}/anonymise}; ADMIN. Audited.
     */
    @Audited("audit_log")
    @PostMapping("/{id}/anonymise")
    @AdminOnly
    public CompetitorAnonymiseService.Result anonymise(@PathVariable Long id) {
        return anonymiseService.anonymise(id, CurrentOfficial.id());
    }

    /** Who changed how a competitor's name is said aloud, and when. {@code GET /{id}/changes}; ADMIN. */
    @GetMapping("/{id}/changes")
    @AdminOnly
    public List<CompetitorChangeDto> changes(@PathVariable Long id) {
        return competitorQueryService.listChanges(id);
    }

    /**
     * Set, change or clear how a competitor's name is said aloud (#119). Any official may, since it is
     * often noticed on the day; each change is recorded with who made it. {@code PUT /{id}/spoken-name}; ADMIN,
     * RACE_DIRECTOR or REFEREE. Answers with the competitor as saved.
     */
    @Audited("competitor_audit_log")
    @PutMapping("/{id}/spoken-name")
    public CompetitorSummaryDto setSpokenName(@PathVariable Long id,
                                              @RequestBody SpokenNameRequest body) {
        Competitor c = competitorService.setSpokenName(id, body.spokenName(), CurrentOfficial.id());
        return new CompetitorSummaryDto(c.getId(), c.getDisplayName(), c.getBrcaNumber(), c.getHomeClub(),
                c.getSpokenName(), c.speechName(), c.getNameVisibility().name(), c.categoryTags());
    }

    /**
     * Shows the competitor's full name, initials only, or no name on every public screen and in the live feed
     * (#265). Race directors and admins; officials' own screens keep the full name.
     * {@code PUT /{id}/name-visibility}. Answers with the competitor as saved. Audited.
     */
    @Audited("audit_log")
    @PutMapping("/{id}/name-visibility")
    @DirectorOrAdmin
    public CompetitorSummaryDto setNameVisibility(@PathVariable Long id,
                                                  @Valid @RequestBody NameVisibilityRequest body) {
        Competitor c = nameVisibilityService.set(id, body.nameVisibility(), CurrentOfficial.id());
        return new CompetitorSummaryDto(c.getId(), c.getDisplayName(), c.getBrcaNumber(), c.getHomeClub(),
                c.getSpokenName(), c.speechName(), c.getNameVisibility().name(), c.categoryTags());
    }

    /**
     * Sets the category tags a competitor holds, such as Junior, Vet or F-Grade, which a championship can split
     * its standings by (#494). Race directors and admins. {@code PUT /{id}/categories}. 400 for more than 8 tags,
     * a tag over 30 characters or one with a comma. Answers with the competitor as saved. Audited.
     */
    @Audited("audit_log")
    @PutMapping("/{id}/categories")
    @DirectorOrAdmin
    public CompetitorSummaryDto setCategories(@PathVariable Long id,
                                              @Valid @RequestBody CategoriesRequest body) {
        Competitor c = categoryService.set(id, body.categories(), CurrentOfficial.id());
        return new CompetitorSummaryDto(c.getId(), c.getDisplayName(), c.getBrcaNumber(), c.getHomeClub(),
                c.getSpokenName(), c.speechName(), c.getNameVisibility().name(), c.categoryTags());
    }

    /**
     * Speaks the text with the club's current Piper voice so an admin can hear a spoken name before saving
     * it (#119). 503 when Piper is not reachable; the page then uses the browser voice.
     * {@code POST /spoken-name/preview}, answered as {@code audio/wav}; any of the three roles. Changes nothing.
     */
    @PostMapping("/spoken-name/preview")
    public ResponseEntity<byte[]> previewSpokenName(@Valid @RequestBody SpeechPreviewRequest body) {
        // No club voice: null leaves it to Piper's configured default
        byte[] wav = piperClient.synthesize(body.text().trim(), clubProfileService.defaultVoiceId().orElse(null));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/wav")).body(wav);
    }
}
