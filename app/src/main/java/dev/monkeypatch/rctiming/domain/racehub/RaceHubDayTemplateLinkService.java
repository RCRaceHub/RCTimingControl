package dev.monkeypatch.rctiming.domain.racehub;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplate;
import dev.monkeypatch.rctiming.domain.daytemplate.DayTemplateService;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Links a RaceHub race format to one of the club's day templates, once for the whole club (#871). It does what
 * {@link RaceHubFormatsService} does for format templates, for the experimental day planner: the organiser picks a
 * format per meeting in RaceHub, and an import of that meeting offers the linked day template as the event's plan.
 * Nothing here asks RaceHub, so it works whether or not RaceHub is reachable or configured; an unlinked format changes
 * nothing and the official starts the plan from a template, or blank, by hand. Each write is one transaction, ADMIN
 * only at the controller.
 */
@Service
public class RaceHubDayTemplateLinkService {

    private final RaceHubDayTemplateLinkRepository linkRepository;
    private final DayTemplateService dayTemplateService;
    private final AuditService audit;

    public RaceHubDayTemplateLinkService(RaceHubDayTemplateLinkRepository linkRepository,
                                         DayTemplateService dayTemplateService, AuditService audit) {
        this.linkRepository = linkRepository;
        this.dayTemplateService = dayTemplateService;
        this.audit = audit;
    }

    /** Every link as RaceHub format id to day template id, ordered by format id. */
    @ReadTransaction
    public Map<String, Long> list() {
        Map<String, Long> links = new LinkedHashMap<>();
        for (RaceHubDayTemplateLink link : linkRepository.findAllOrderByFormatKey()) {
            links.put(link.getFormatKey(), link.getDayTemplateId());
        }
        return links;
    }

    /**
     * Links a RaceHub format to a day template for the whole club, replacing an earlier link for the same format, and
     * records {@code RACEHUB_DAY_TEMPLATE_LINKED}.
     *
     * @throws dev.monkeypatch.rctiming.domain.EntityNotFoundException if the template does not exist (HTTP 404)
     * @throws IllegalArgumentException if the format id is blank or too long (HTTP 400)
     */
    @Transactional
    public void link(Actor actor, String formatKey, Long dayTemplateId) {
        if (formatKey == null || formatKey.isBlank() || formatKey.strip().length() > 150) {
            throw new IllegalArgumentException("A RaceHub format id of up to 150 characters is required");
        }
        String key = formatKey.strip();
        DayTemplate template = dayTemplateService.findById(dayTemplateId);
        RaceHubDayTemplateLink link = linkRepository.findByFormatKey(key).orElseGet(() -> {
            RaceHubDayTemplateLink l = new RaceHubDayTemplateLink();
            l.setFormatKey(key);
            return l;
        });
        link.setDayTemplateId(template.getId());
        linkRepository.save(link);
        audit.entry(actor, "RACEHUB_DAY_TEMPLATE_LINKED").entity("day_template", template.getId())
                .summary("Linked the RaceHub race format " + key + " to the day template " + template.getName())
                .record();
    }

    /** Removes the club's link for a format, if there is one, and records {@code RACEHUB_DAY_TEMPLATE_UNLINKED}. */
    @Transactional
    public void unlink(Actor actor, String formatKey) {
        linkRepository.findByFormatKey(formatKey == null ? "" : formatKey.strip()).ifPresent(link -> {
            linkRepository.deleteById(link.getId());
            audit.entry(actor, "RACEHUB_DAY_TEMPLATE_UNLINKED").entity("day_template", link.getDayTemplateId())
                    .summary("Removed the day template link for the RaceHub race format " + link.getFormatKey())
                    .record();
        });
    }
}
