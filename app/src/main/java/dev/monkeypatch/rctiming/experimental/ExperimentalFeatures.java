package dev.monkeypatch.rctiming.experimental;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * The features currently in test behind an admin switch (#886). Add an {@link ExperimentalFeature} to {@link #LIVE}
 * when a new feature ships behind a switch, gate it with {@link ExperimentalSettingsService#isOn}, and remove the
 * entry when the feature becomes the normal way (the day planner, #869, did on 2026-11-30). While the list is empty
 * the Experimental menu entry and page are hidden, so a club with nothing in test sees nothing about it.
 */
@Component
public class ExperimentalFeatures {

    /** The features in test now. Empty when nothing is. */
    static final List<ExperimentalFeature> LIVE = List.of(
            new ExperimentalFeature("nextHeatButton", "Next heat button",
                    "After a heat finishes, race control offers the next heat as one button that opens it and calls "
                            + "the grid."),
            new ExperimentalFeature("raceKeys", "Race control keys",
                    "Space does what the big race control button says, N opens the next heat and S stops the race."),
            new ExperimentalFeature("quickFinish", "Finish without asking",
                    "Finish Race does not ask for confirmation when every car has taken the flag, and names the cars "
                            + "still out when some have not."),
            new ExperimentalFeature("wrongHeatBulk", "Wrong-heat clean-up",
                    "The wrong-heat alert counts the drivers waiting and has one Disapprove all button."),
            new ExperimentalFeature("marshalLaps", "Marshal laps on live rows",
                    "Each live timing row gets a minus and plus beside its laps, so the race director can give or "
                            + "take off a lap while the race runs, with an Undo."),
            new ExperimentalFeature("reportDialog", "One Report dialog",
                    "Referee and race control rows get one Report button: tap a reason, tap what happens (note only, "
                            + "5 s, 10 s, minus a lap or a custom time) and Record, with no typing. It replaces the "
                            + "separate Incident and Penalty dialogs on the referee page."),
            new ExperimentalFeature("walkInDrawer", "Walk-in drawer",
                    "The run order panel on race control gets an Add walk-in button that opens a side drawer: pick "
                            + "the class, the driver and the heat without leaving the race."),
            new ExperimentalFeature("swapPopover", "Transponder swap on the cockpit",
                    "The run order panel on race control gets a Swap transponder button that opens the swap form in "
                            + "a dialog, so a failed transponder is fixed without leaving the race."),
            new ExperimentalFeature("pinnedWrongHeat", "Wrong-heat alert at the top",
                    "The wrong-heat alert sits straight under the race heading, above the live timing table, so it "
                            + "cannot be missed or pushed off screen by a long field."),
            new ExperimentalFeature("wrongHeatUnderResults", "Wrong-heat list under the results",
                    "While a race is running or stopped, the cars seen in the wrong heat are listed straight under "
                            + "the live results, always open, with their Approve and Disapprove buttons. It takes "
                            + "over from the alert at the top when both are on."),
            new ExperimentalFeature("startMeetingButton", "One Start meeting button",
                    "A meeting that is not linked to RaceHub gets a Start meeting button on its event page that "
                            + "publishes, opens, closes entries and starts it in one go, without the separate "
                            + "confirmation for closing entries."),
            new ExperimentalFeature("plannerPrefill", "Planner spans start filled",
                    "A new span in the day planner starts with one class group holding every class of the event, "
                            + "instead of empty, so a simple day needs no ticking."),
            new ExperimentalFeature("copyMeeting", "Create from a previous meeting",
                    "The Create Event dialog suggests the next Saturday, takes the track, and can start from a "
                            + "previous meeting: its classes, their formats and its day plan are copied (not "
                            + "entries or results) and the new event opens."),
            new ExperimentalFeature("entryQuickAdd", "Quick-add row on Entries",
                    "The Entries tab gets a row under the table: type a name and a transponder number and press "
                            + "Enter to add a walk-in, then the next, without opening a dialog each time."),
            new ExperimentalFeature("entryPaste", "Paste a list of entries",
                    "The Entries tab gets a Paste a list button: paste one driver per line (name, transponder "
                            + "number), for example from a spreadsheet, and add them all at once."),
            new ExperimentalFeature("entryInlineTransponder", "Edit a transponder on its row",
                    "Each entry row on the Entries tab gets a pencil to change the primary transponder in place. "
                            + "It is the same audit-logged change as the swap on race control."),
            new ExperimentalFeature("meetingChecklist", "Meeting checklist on the event page",
                    "The event's Overview tab starts with a checklist of the track, classes, entries and day plan, "
                            + "each ticked or with a link to where it is set."),
            new ExperimentalFeature("dayWrapUp", "Day wrap-up on the event page",
                    "An event that is in progress or completed gets a Results tab with the end of the day as a "
                            + "checklist: completed, print results, championships, RaceHub results sent and a "
                            + "backup, each with a link."),
            new ExperimentalFeature("printPage", "One Print page in the menu",
                    "A Print entry in the admin menu lists every event that has raced, finished ones included, "
                            + "each with its print centre, and links the championship, practice and printable guides."),
            new ExperimentalFeature("backupDownload", "Download a backup",
                    "Each backup on the Backups page gets a Download button, so a copy can be taken off the laptop "
                            + "in one click. Who downloaded it is recorded in the audit log."),
            new ExperimentalFeature("menuGroups", "Admin menu in four groups",
                    "The admin menu is regrouped into Meeting, People, Setup and System, so every entry fits on a "
                            + "laptop screen and race jobs are not mixed with system jobs."),
            new ExperimentalFeature("phoneNav", "Phone tab bar on the public pages",
                    "The schedule, results and standings pages get a tab bar along the bottom of a phone screen "
                            + "to move between Schedule, Results and the live race."),
            new ExperimentalFeature("findMyName", "Find my name on the public pages",
                    "A spectator can type their name once on the schedule or results pages; it is kept on their "
                            + "phone only and their rows are highlighted in every results list."),
            new ExperimentalFeature("scheduleToday", "Schedule: today and upcoming first",
                    "The public schedule lists today's and upcoming meetings first, soonest at the top, then past "
                            + "meetings newest first, instead of one list by date."),
            new ExperimentalFeature("restoreGuide", "Guided restore on Backups",
                    "Each backup on the Backups page gets a Restore button that shows the exact stop, restore and "
                            + "start commands for that backup on the chosen system, to copy one at a time. It runs "
                            + "nothing itself."),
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
            new ExperimentalFeature("landingChooser", "Start page with two choices",
                    "The address with no page after it shows a small page with Spectator and Staff sign in "
                            + "buttons, and a Live now link while a race is running, instead of going straight to the "
                            + "sign-in page."),
            new ExperimentalFeature("driverVoice", "Driver voice (earpiece calls)",
                    "A driver opens the Listen page on their phone, picks their name once for the meeting and hears "
                            + "short spoken calls in an earpiece: lap time, gaps to the cars ahead and behind, and "
                            + "whether they are closing. The race director can turn it off for a race."),
            new ExperimentalFeature("overlayClock", "Race clock panel on the overlay",
                    "The streaming overlay gets a Race clock part you can drop into any zone: the count to the next "
                            + "heat's start, then time so far, the race length and the time left, then the time to "
                            + "finish once the time is up. The timing tower no longer shows its own clock."),
            new ExperimentalFeature("publicPractice", "Practice times on drivers' phones",
                    "A Practice page anyone on the venue network can open (/practice) shows the running open practice "
                            + "session as a live table by name, with a find-my-name box that highlights your row. "
                            + "Transponder numbers and unnamed cars are never shown."),
            new ExperimentalFeature("announcerQueue", "Announcer queue",
                    "Spoken calls and clips go through one queue, so they never talk over each other. Race control's "
                            + "calls are high importance: one that arrives cuts in on a lower call with a short fade "
                            + "(unless that call is nearly finished). Next race and running order wait their turn and "
                            + "are never dropped. Practice laps and car-by-car finishes are dropped if they wait too "
                            + "long. Speech ducks under horns and beeps."),
            new ExperimentalFeature("voiceGrid", "Voice settings per call",
                    "Audio Settings gets a Voice section: a master speed and, for each kind of call, its own speed "
                            + "(1.0 to 2.0) and how drivers are named (whole name, first name, or car number only). "
                            + "Without the switch the speeds are not applied; name styles already saved stay in force."));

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
