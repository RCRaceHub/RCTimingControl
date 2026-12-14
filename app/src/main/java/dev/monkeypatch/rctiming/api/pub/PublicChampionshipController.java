package dev.monkeypatch.rctiming.api.pub;

import dev.monkeypatch.rctiming.query.championship.ChampionshipInfoDto;
import dev.monkeypatch.rctiming.query.championship.StandingsRowDto;
import dev.monkeypatch.rctiming.query.publicdata.PublicDataService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Public (no-auth) endpoint for championship standings, under {@code /api/v1/championships}.
 * CHAMP-05.
 *
 * No @PreAuthorize — permitted via SecurityConfig.requestMatchers().permitAll().
 * EntityNotFoundException from ChampionshipStandingsQuery.computeStandings() is mapped to 404
 * by GlobalExceptionHandler.
 */
@RestController
@RequestMapping("/api/v1/championships")
public class PublicChampionshipController {

    private final PublicDataService data;

    public PublicChampionshipController(PublicDataService data) {
        this.data = data;
    }

    /**
     * Standings for one championship, worked out on demand from the result snapshots, ranked.
     * {@code GET /api/v1/championships/{id}}, anonymous. Driver names are replaced by the public form
     * ({@code PublicNames}, #265). 404 if the championship does not exist.
     */
    @GetMapping("/{id}")
    public List<StandingsRowDto> getStandings(@PathVariable Long id) {
        return data.standings(id);
    }

    /**
     * The championship's name and the classes it scores, to head the standings tables.
     * {@code GET /api/v1/championships/{id}/info}, anonymous. 404 if the championship does not exist.
     */
    @GetMapping("/{id}/info")
    public ChampionshipInfoDto getInfo(@PathVariable Long id) {
        return data.championship(id);
    }
}
