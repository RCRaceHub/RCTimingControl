package dev.monkeypatch.rctiming.api.admin;

import dev.monkeypatch.rctiming.api.admin.dto.LinkRaceHubClassRequest;
import dev.monkeypatch.rctiming.api.admin.dto.LinkRaceHubDayTemplateRequest;
import dev.monkeypatch.rctiming.api.admin.dto.LinkRaceHubFormatRequest;
import dev.monkeypatch.rctiming.api.admin.dto.RaceHubClassesDto;
import dev.monkeypatch.rctiming.api.admin.dto.RaceHubFormatsDto;
import dev.monkeypatch.rctiming.api.admin.dto.ResolvedRaceHubClassDto;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import dev.monkeypatch.rctiming.domain.racehub.RaceHubClassLinkService;
import dev.monkeypatch.rctiming.domain.racehub.RaceHubClassesService;
import dev.monkeypatch.rctiming.domain.racehub.RaceHubDayTemplateLinkService;
import dev.monkeypatch.rctiming.domain.racehub.RaceHubFormatsService;
import dev.monkeypatch.rctiming.security.AdminOnly;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * The "RaceHub classes" screen: the club's classes as RaceHub lists them, and linking each to a racing class once for
 * the whole club. Under {@code /api/v1/admin/racehub}; ADMIN only. RCTC asks RaceHub, using the club's key from the
 * settings file.
 */
@RestController
@RequestMapping("/api/v1/admin/racehub")
@AdminOnly
public class RaceHubClassesController {

    private final RaceHubClassesService classesService;
    private final RaceHubClassLinkService linkService;
    private final RaceHubFormatsService formatsService;
    private final RaceHubDayTemplateLinkService dayTemplateLinks;

    public RaceHubClassesController(RaceHubClassesService classesService, RaceHubClassLinkService linkService,
                                    RaceHubFormatsService formatsService,
                                    RaceHubDayTemplateLinkService dayTemplateLinks) {
        this.classesService = classesService;
        this.linkService = linkService;
        this.formatsService = formatsService;
        this.dayTemplateLinks = dayTemplateLinks;
    }

    /**
     * The club's classes now, inactive ones included, each with its link. A RaceHub that cannot be reached or
     * refuses the key is still a 200 with {@code error} set, so the page can show why. Calling it again re-fetches.
     */
    @GetMapping("/classes")
    public RaceHubClassesDto classes() {
        return RaceHubClassesDto.from(classesService.list());
    }

    /**
     * Links club classes to racing classes for the whole club, no event involved: each to an existing racing class or
     * a new one made from {@code createName}. 400 for a bad request, 404 for an unknown racing class. Audited.
     */
    @Audited("audit_log")
    @PostMapping("/class-links")
    public List<ResolvedRaceHubClassDto> link(@RequestBody List<LinkRaceHubClassRequest> requests) {
        return linkService.link(CurrentOfficial.actor(), requests.stream()
                        .map(r -> new RaceHubClassLinkService.Resolution(r.clubClassId(), r.racingClassId(),
                                r.createName(), null)).toList())
                .stream().map(ResolvedRaceHubClassDto::from).toList();
    }

    /**
     * The club's race formats as RaceHub lists them, each with the format template it is linked to. Like
     * {@link #classes()}, an unreachable RaceHub is a 200 with {@code error} set.
     */
    @GetMapping("/formats")
    public RaceHubFormatsDto formats() {
        return RaceHubFormatsDto.from(formatsService.list());
    }

    /**
     * Links a RaceHub race format to a format template for the whole club, or removes the link when
     * {@code templateId} is null. 404 for an unknown template. Audited.
     */
    @Audited("audit_log")
    @PutMapping("/format-links")
    public void linkFormat(@RequestBody @Valid LinkRaceHubFormatRequest request) {
        if (request.templateId() == null) {
            formatsService.unlink(CurrentOfficial.actor(), request.formatId());
        } else {
            formatsService.link(CurrentOfficial.actor(), request.formatId(), request.templateId());
        }
    }

    /**
     * The day template linked to each RaceHub race format, as format id to day template id (#871). Asks RaceHub for
     * nothing, so it answers with RaceHub unreachable or not set up.
     */
    @GetMapping("/day-template-links")
    public Map<String, Long> dayTemplateLinks() {
        return dayTemplateLinks.list();
    }

    /**
     * Links a RaceHub race format to a day template for the whole club, or removes the link when
     * {@code dayTemplateId} is null. 404 for an unknown template. Audited.
     */
    @Audited("audit_log")
    @PutMapping("/day-template-links")
    public void linkDayTemplate(@RequestBody @Valid LinkRaceHubDayTemplateRequest request) {
        if (request.dayTemplateId() == null) {
            dayTemplateLinks.unlink(CurrentOfficial.actor(), request.formatId());
        } else {
            dayTemplateLinks.link(CurrentOfficial.actor(), request.formatId(), request.dayTemplateId());
        }
    }
}
