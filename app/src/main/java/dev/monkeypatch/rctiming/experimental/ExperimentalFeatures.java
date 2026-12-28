package dev.monkeypatch.rctiming.experimental;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * The features currently in test behind an admin switch (#886). Add an {@link ExperimentalFeature} to {@link #LIVE}
 * when a new feature ships behind a switch, gate it with {@link ExperimentalSettingsService#isOn}, and remove the
 * entry when the feature becomes the normal way (the day planner, #869, did on 2026-11-30, and so did the usability,
 * voice, audio and overlay experiments on 2026-12-13). While the list is empty the Experimental menu entry and
 * page are hidden, so a club with nothing in test sees nothing about it.
 */
@Component
public class ExperimentalFeatures {

    /** The features in test now. Empty when nothing is. */
    static final List<ExperimentalFeature> LIVE = List.of(
            new ExperimentalFeature("autoRunAsk", "Ask before auto run switches on",
                    "Starting a race by hand never switches auto run on by itself. Race control asks Run the day "
                            + "for me, or No thanks, and shows an AUTO ON chip while it is running."),
            new ExperimentalFeature("rotateHeats", "Rotate heats each round",
                    "A Bump Up or Points Finals format gets a Rotate heats each round tick in its qualifying "
                            + "settings: every round is planned when the run order is made so each driver meets as "
                            + "many different rivals as the heat size allows (Reedy)."),
            new ExperimentalFeature("firstsTieBreak", "Most 1sts tie-break",
                    "A Bump Up or Points Finals format gets a tick in its qualifying settings: a tie on "
                            + "points goes to the most 1sts, then 2nds, then the fastest counting round (Reedy)."),
            new ExperimentalFeature("busyTrack", "Quieter open practice calls when busy",
                    "Open practice lap calls step down as the track fills: whole names up to a number of cars, first "
                            + "names up to a higher number, then the transponder number and the lap time with no "
                            + "name. Open practice only; race calls are not affected."),
            new ExperimentalFeature("heatBoard", "Heat organiser board",
                    "Race control's Heat line-ups panel gets a Board tab: a column per heat with a card for each "
                            + "driver, showing how they did in the class's earlier rounds. Drag cards between heats "
                            + "or to another grid place to stage changes, undo and redo them, then press Apply to "
                            + "make them all at once. Lock a driver or a heat to keep it as it is. Balance evens up "
                            + "the heats, and two drivers of a heat who share a transponder number are flagged. The "
                            + "list view stays."),
            new ExperimentalFeature("placeOutlook", "Place outlook in race control",
                    "Race control gets an Outlook panel for a class ranked by low points: where each driver is "
                            + "heading while qualifying runs (the best and worst rank the rounds still to run could "
                            + "leave them in, and the final that leads to). Assumes each driver finishes where "
                            + "they start. Officials only."),
            new ExperimentalFeature("scrutineering", "Scrutineering checks",
                    "Each event can collect technical checks on the cars (per-class checklists, random picks, a "
                            + "scrutineer screen) and optionally hold a heat's start until its drivers are checked. "
                            + "Each event chooses Off, Record only or Hold; with this switch off, events run as "
                            + "before."),
            new ExperimentalFeature("practiceMatch", "Match practice drivers from history",
                    "Open practice names a car from every driver's transponder list (past and upcoming events, "
                            + "earlier practice): one driver on record is named automatically with a Matched tag, "
                            + "several are offered as suggestions in the name dialog. An open practice tied to an "
                            + "event marks cars that are not on its entry list as Not entered (they are still "
                            + "timed). Race control only."),
            new ExperimentalFeature("liveCarImages", "Large car photos on the Live Race screen",
                    "The Live Race board (/boards/live-race) shows each car's photo in a column of its own, sized to "
                            + "the number of cars (about 1.85 times today's size for a 10-car heat on a 1080p TV, "
                            + "larger for a small heat). With the switch off the small photo stays beside the "
                            + "driver's name."));

    private final List<ExperimentalFeature> features;

    public ExperimentalFeatures() {
        this(LIVE);
    }

    ExperimentalFeatures(List<ExperimentalFeature> features) {
        this.features = List.copyOf(features);
    }

    /** Every feature in test, in the order the page shows them. */
    public List<ExperimentalFeature> all() {
        return features;
    }

    /** Whether {@code key} names a feature in test. */
    public boolean knows(String key) {
        return features.stream().anyMatch(f -> f.key().equals(key));
    }
}
