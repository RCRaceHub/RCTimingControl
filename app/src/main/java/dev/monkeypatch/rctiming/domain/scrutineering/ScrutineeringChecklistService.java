package dev.monkeypatch.rctiming.domain.scrutineering;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import dev.monkeypatch.rctiming.domain.audit.AuditService;
import dev.monkeypatch.rctiming.domain.format.EventClass;
import dev.monkeypatch.rctiming.domain.format.EventClassRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * The checklists of scrutineering (#1156): the club's template per racing class, edited by an admin, and the copy an
 * event class takes of it. The copy is made the first time an event class's checklist is asked for, so editing the
 * template afterwards leaves that event alone, as race formats do (FORMAT-06). Runs in the caller's request on the
 * write connection; a missing racing class or event class is a 404.
 */
@Service
@Transactional
public class ScrutineeringChecklistService {

    private final ScrutineeringItemRepository items;
    private final EventClassRepository eventClasses;
    private final AuditService audit;

    public ScrutineeringChecklistService(ScrutineeringItemRepository items, EventClassRepository eventClasses,
                                         AuditService audit) {
        this.items = items;
        this.eventClasses = eventClasses;
        this.audit = audit;
    }

    /** The club's template for a racing class, in the order shown. */
    @Transactional(readOnly = true)
    public List<ScrutineeringItem> template(Long racingClassId) {
        return items.findByRacingClassId(racingClassId);
    }

    /**
     * Replaces a racing class's template with the given items, in the order given. Items keep no identity across a
     * save, which is safe because events work from their own copy. Audited.
     */
    public List<ScrutineeringItem> saveTemplate(Actor actor, Long racingClassId, List<ScrutineeringItem> edited) {
        items.deleteByRacingClassId(racingClassId);
        List<ScrutineeringItem> saved = new ArrayList<>();
        int order = 0;
        for (ScrutineeringItem item : edited) {
            ScrutineeringItem copy = new ScrutineeringItem();
            copyFields(item, copy);
            copy.setRacingClassId(racingClassId);
            copy.setSortOrder(order++);
            saved.add(items.save(copy));
        }
        audit.entry(actor, "SCRUTINEERING_TEMPLATE_SAVED").entity("racing_class", racingClassId)
                .summary("Saved the scrutineering checklist (" + saved.size() + " items)")
                .record();
        return saved;
    }

    /**
     * An event class's own checklist, copied from its racing class's template the first time it is asked for. An
     * event class with no racing class, or whose class has no template, has an empty checklist.
     */
    public List<ScrutineeringItem> forEventClass(Long eventClassId) {
        List<ScrutineeringItem> own = items.findByEventClassId(eventClassId);
        if (!own.isEmpty()) {
            return own;
        }
        EventClass eventClass = eventClasses.getOrThrow(eventClassId);
        if (eventClass.getRacingClassId() == null) {
            return own;
        }
        List<ScrutineeringItem> copies = new ArrayList<>();
        for (ScrutineeringItem item : items.findByRacingClassId(eventClass.getRacingClassId())) {
            ScrutineeringItem copy = new ScrutineeringItem();
            copyFields(item, copy);
            copy.setEventClassId(eventClassId);
            copy.setSortOrder(item.getSortOrder());
            copies.add(items.save(copy));
        }
        return copies;
    }

    /**
     * Suggested items from the 2025 BRCA 1/10 electric off-road rules, for the editor's Load suggestions button.
     * Limits differ per class and year, so these are text for an admin to edit and are never saved by themselves.
     */
    public static List<ScrutineeringItem> brcaSuggestions() {
        return List.of(
                suggestion("Weight", "Minimum weight including the transponder (BRCA 23.3)", false),
                suggestion("Size and wings", "Maximum 460 mm long and 250 mm wide, wing limits (BRCA 23.3)", false),
                suggestion("Wheels and tyres", "Maximum tyre diameter 90 mm, no foam tyres (BRCA 23.7 to 23.9)", false),
                suggestion("Body", "Three BRCA numbers, securely fitted, hole limits (BRCA 22.6 to 22.8)", false),
                suggestion("Battery", "Nominal 7.6 V, charge maximum 8.40 V, approved pack, in a LiPo sack "
                        + "(BRCA 25.1 to 25.6)", true),
                suggestion("Motor and speed controller", "On the approved list, no reverse (BRCA 24.2, 23.5)", false),
                suggestion("Transponder", "The number matches the entry (BRCA 15.7)", false));
    }

    private static ScrutineeringItem suggestion(String name, String limit, boolean random) {
        ScrutineeringItem item = new ScrutineeringItem();
        item.setName(name);
        item.setLimitText(limit);
        item.setApplies(random ? ScrutineeringApplies.RANDOM : ScrutineeringApplies.ALL);
        return item;
    }

    private static void copyFields(ScrutineeringItem from, ScrutineeringItem to) {
        to.setName(from.getName());
        to.setLimitText(from.getLimitText());
        to.setApplies(from.getApplies());
        to.setRandomPercent(from.getRandomPercent());
        to.setCarryOver(from.getCarryOver());
        to.setPostRace(from.isPostRace());
    }
}
