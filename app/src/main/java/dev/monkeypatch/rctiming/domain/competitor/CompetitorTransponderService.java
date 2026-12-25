package dev.monkeypatch.rctiming.domain.competitor;

import dev.monkeypatch.rctiming.domain.EntityNotFoundException;
import dev.monkeypatch.rctiming.persistence.ReadTransaction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

/**
 * Keeps each competitor's list of transponder numbers (#1177): the full history of numbers linked to the driver,
 * across every event and practice session. The list fills itself: {@code EntryRepository} and
 * {@code PracticeDriverRepository} record the numbers whenever an entry or a practice naming is saved, so this
 * service is only for the competitor page. It never changes which numbers an entry times; races keep using the
 * entry's own numbers.
 *
 * <p>Every method joins the caller's transaction, so a number is recorded only when the change that used it commits.
 * It may run on a request thread or an import; the timing thread never calls it.
 */
@Service
public class CompetitorTransponderService {

    /** The longest label accepted. */
    public static final int MAX_LABEL_LENGTH = 100;

    private final CompetitorTransponderRepository repository;
    private final CompetitorRepository competitorRepository;
    private final Clock clock;

    @Autowired
    public CompetitorTransponderService(CompetitorTransponderRepository repository,
                                        CompetitorRepository competitorRepository) {
        this(repository, competitorRepository, Clock.systemUTC());
    }

    CompetitorTransponderService(CompetitorTransponderRepository repository,
                                 CompetitorRepository competitorRepository, Clock clock) {
        this.repository = repository;
        this.competitorRepository = competitorRepository;
        this.clock = clock;
    }

    /** The competitor's numbers, most recently seen first. @throws EntityNotFoundException if no such competitor */
    @ReadTransaction
    public List<CompetitorTransponder> list(Long competitorId) {
        requireCompetitor(competitorId);
        return repository.findByCompetitor(competitorId);
    }

    /**
     * Adds a number to the competitor by hand, or brings back one marked no longer in use, with an optional label.
     *
     * @throws EntityNotFoundException if there is no such competitor
     * @throws IllegalArgumentException if the number is blank or the label is too long
     */
    @Transactional
    public List<CompetitorTransponder> add(Long competitorId, String number, String label) {
        requireCompetitor(competitorId);
        if (number == null || number.isBlank()) {
            throw new IllegalArgumentException("Enter a transponder number");
        }
        String text = number.trim();
        repository.recordUse(competitorId, text, CompetitorTransponderSource.MANUAL, clock.instant(), clock.instant(), true);
        if (label != null) {
            setLabel(competitorId, text, label);
        }
        return repository.findByCompetitor(competitorId);
    }

    /**
     * Marks a number in use or no longer in use. A number no longer in use stays in the history but is not used to
     * name cars in practice.
     *
     * @throws EntityNotFoundException if the competitor has no such number
     */
    @Transactional
    public List<CompetitorTransponder> setActive(Long competitorId, String number, boolean active) {
        if (!repository.setActive(competitorId, number, active)) {
            throw new EntityNotFoundException("That competitor has no transponder " + number);
        }
        return repository.findByCompetitor(competitorId);
    }

    /**
     * Sets or clears a number's label.
     *
     * @throws EntityNotFoundException if the competitor has no such number
     * @throws IllegalArgumentException if the label is too long
     */
    @Transactional
    public List<CompetitorTransponder> setLabel(Long competitorId, String number, String label) {
        String text = label == null || label.isBlank() ? null : label.trim();
        if (text != null && text.length() > MAX_LABEL_LENGTH) {
            throw new IllegalArgumentException("The label can be at most " + MAX_LABEL_LENGTH + " characters");
        }
        if (!repository.setLabel(competitorId, number, text)) {
            throw new EntityNotFoundException("That competitor has no transponder " + number);
        }
        return repository.findByCompetitor(competitorId);
    }

    /**
     * Changes a number's label and/or whether it is in use, in one transaction so a refusal leaves both as they were.
     * A null {@code label} or {@code active} is left unchanged; a blank label clears it.
     *
     * @throws EntityNotFoundException if the competitor has no such number
     * @throws IllegalArgumentException if the label is too long
     */
    @Transactional
    public List<CompetitorTransponder> update(Long competitorId, String number, String label, Boolean active) {
        if (label != null) {
            setLabel(competitorId, number, label);
        }
        if (active != null) {
            setActive(competitorId, number, active);
        }
        requireCompetitor(competitorId);
        return repository.findByCompetitor(competitorId);
    }

    private void requireCompetitor(Long competitorId) {
        if (competitorRepository.findById(competitorId).isEmpty()) {
            throw new EntityNotFoundException("No competitor " + competitorId);
        }
    }
}
