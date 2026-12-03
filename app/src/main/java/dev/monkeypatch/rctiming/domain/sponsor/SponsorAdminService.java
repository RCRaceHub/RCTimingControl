package dev.monkeypatch.rctiming.domain.sponsor;

import dev.monkeypatch.rctiming.domain.audit.Actor;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * The admin operations on the sponsors of one owner (an event or an overlay theme), so one controller,
 * {@code AbstractSponsorController}, serves both. Each change is one write transaction with an audit row. A bad name or
 * logo throws {@link IllegalArgumentException} (400); a missing owner or sponsor throws {@code EntityNotFoundException}
 * (404); a sponsor of another owner is reported as missing.
 *
 * @param <S> the kind of sponsor
 */
public interface SponsorAdminService<S extends Sponsor> {

    /** The owner's sponsors in display order. */
    List<S> list(long ownerId);

    /** Adds a sponsor at the end of the owner's list. */
    S create(Actor actor, long ownerId, String name);

    /** Renames a sponsor. */
    S rename(Actor actor, long ownerId, long sponsorId, String name);

    /** Sets the display order; sponsors left out keep their relative order after those listed. */
    List<S> reorder(Actor actor, long ownerId, List<Long> orderedIds);

    /** Removes a sponsor. */
    void delete(Actor actor, long ownerId, long sponsorId);

    /** Stores the uploaded image as the sponsor's logo. */
    S uploadLogo(Actor actor, long ownerId, long sponsorId, MultipartFile file);
}
