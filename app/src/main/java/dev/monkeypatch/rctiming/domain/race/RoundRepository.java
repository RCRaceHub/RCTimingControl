package dev.monkeypatch.rctiming.domain.race;

import dev.monkeypatch.rctiming.jooq.generated.tables.records.RoundsRecord;
import dev.monkeypatch.rctiming.persistence.JooqRepository;
import org.jooq.DSLContext;
import org.mapstruct.factory.Mappers;
import org.springframework.stereotype.Repository;

import java.util.List;

import static dev.monkeypatch.rctiming.jooq.generated.tables.Rounds.ROUNDS;

/** Repository for {@link Round} ({@code rounds}). */
@Repository
public class RoundRepository extends JooqRepository<Round, RoundsRecord> {

    private static final RoundMapper MAPPER = Mappers.getMapper(RoundMapper.class);

    public RoundRepository(DSLContext dsl) {
        super(dsl, ROUNDS, ROUNDS.ID);
    }

    public List<Round> findByEventIdOrderBySequenceInEvent(Long eventId) {
        return findWhere(ROUNDS.EVENT_ID.eq(eventId), ROUNDS.SEQUENCE_IN_EVENT.asc(), ROUNDS.ID.asc());
    }

    /**
     * Whether a later round of the same event has started (it is running or completed). The grids of that round were
     * seeded from this one, so a correction to this round's heats is locked (#956). A plain read: it takes the
     * connection of the transaction it is called in, so a read-pool query or a write both work.
     */
    public boolean isLockedByLaterRound(Long roundId) {
        Round round = getOrThrow(roundId);
        return findByEventIdOrderBySequenceInEvent(round.getEventId()).stream()
                .anyMatch(later -> later.getSequenceInEvent() > round.getSequenceInEvent()
                        && later.getStatus() != RoundStatus.PENDING);
    }

    public boolean existsByEventId(Long eventId) {
        return dsl.fetchExists(ROUNDS, ROUNDS.EVENT_ID.eq(eventId));
    }

    @Override
    protected Round toEntity(RoundsRecord r) {
        return MAPPER.toEntity(r);
    }

    @Override
    protected void toRecord(Round round, RoundsRecord r) {
        MAPPER.toRecord(round, r);
    }
}
