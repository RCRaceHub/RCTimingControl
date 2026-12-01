package dev.monkeypatch.rctiming.api.racecontrol;

import dev.monkeypatch.rctiming.api.racecontrol.dto.LapSplitRequest;
import dev.monkeypatch.rctiming.domain.racecontrol.LapSplitService;
import dev.monkeypatch.rctiming.query.racecontrol.LapReview;
import dev.monkeypatch.rctiming.query.racecontrol.LapReviewQuery;
import dev.monkeypatch.rctiming.security.CurrentOfficial;
import dev.monkeypatch.rctiming.security.DirectorOrAdmin;
import dev.monkeypatch.rctiming.domain.audit.Audited;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lap review and lap splitting for a finished heat (#956). Race director and admin only. Thin: the reading is
 * {@link LapReviewQuery} and the writing is {@link LapSplitService}.
 */
@RestController
@RequestMapping("/api/v1/race-control/race/{raceId}")
@DirectorOrAdmin
public class LapReviewController {

    private final LapReviewQuery lapReviewQuery;
    private final LapSplitService lapSplitService;

    public LapReviewController(LapReviewQuery lapReviewQuery, LapSplitService lapSplitService) {
        this.lapReviewQuery = lapReviewQuery;
        this.lapSplitService = lapSplitService;
    }

    /**
     * Each car's laps with the possible missed laps flagged. {@code GET /lap-review}; 404 if the heat has no stored
     * result (it has not finished).
     */
    @GetMapping("/lap-review")
    public LapReview lapReview(@PathVariable long raceId) {
        return lapReviewQuery.load(raceId);
    }

    /**
     * Splits one lap in two. {@code POST /lap-split}; 200 on success. 400 if the split time is not inside the lap,
     * 403 if {@code unlockEarlierRound} is set by someone who is not an admin, 404 if the car has no such lap, 409
     * if the heat has not finished, its round is locked (a later round has started) and not unlocked, or the lap was
     * split already. The corrected result is rebuilt in the same transaction.
     */
    @Audited("lap_splits")
    @PostMapping("/lap-split")
    public ResponseEntity<Void> lapSplit(@PathVariable long raceId, @Valid @RequestBody LapSplitRequest req,
                                         Authentication auth) {
        if (req.unlockEarlierRound() && auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).noneMatch("ROLE_ADMIN"::equals)) {
            throw new AccessDeniedException("Only an admin can unlock an earlier round");
        }
        lapSplitService.split(raceId, req.entryId(), req.lapNumber(), req.firstPartMs(), req.reason(),
                req.unlockEarlierRound(), CurrentOfficial.id(auth));
        return ResponseEntity.ok().build();
    }
}
