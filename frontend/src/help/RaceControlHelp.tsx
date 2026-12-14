import { GuideLinks } from './GuideLinks';

export function RaceControlHelp() {
  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        The Cockpit is the central race control interface for running a meeting. It shows
        the full run order for the event in the left sidebar, and the main panel updates
        based on the selected race's state — from calling the grid through to live timing
        and final results.
      </p>

      <ul className="mt-3 space-y-1.5 text-sm">
        <li><span className="font-semibold">Generate rounds:</span> A new event has no races. Click "Generate Rounds" to build its practice, qualifying and finals run order.</li>
        <li><span className="font-semibold">Next heat:</span> When a heat finishes, a &quot;Next&quot; strip above its result has an &quot;Open and call grid&quot; button for the next heat.</li>
        <li><span className="font-semibold">Keys:</span> Space does what the big race control button says, N opens the next waiting heat and S stops a running race. Keys are ignored while you type, in a dialog or on a focused button.</li>
        <li><span className="font-semibold">Marshal laps:</span> While a race runs or is stopped, the minus and plus beside a car&apos;s laps take a lap off or give one, with an Undo in the message that appears.</li>
        <li><span className="font-semibold">Report:</span> The Report button on a row opens one dialog for a note, a time penalty or a lap deduction, with no typing apart from Other.</li>
        <li><span className="font-semibold">Add walk-in and Swap transponder:</span> Under the run order, these open a side drawer and a dialog so a late driver or a failed transponder is dealt with without leaving the race.</li>
        <li><span className="font-semibold">Select a race:</span> Click any race in the Run Order sidebar to make it the active race.</li>
        <li><span className="font-semibold">Call Grid:</span> When the race is in Pending state, click "Call Grid" to move it to Grid state and open the Grid Called panel.</li>
        <li><span className="font-semibold">Grid Called:</span> The panel opens on a Drivers tab (start position, car and class, to read out) and has a Marshals tab listing who marshals the heat. Click "Missed duty" on a driver who was not there; the referee can then use "Lose best qualifying round" or "Lap off in finals".</li>
        <li><span className="font-semibold">Start / Stop:</span> Use the "Start Race" button in the Grid Called panel to begin timing (after a short countdown you can cancel), and the "Stop" button during a running race to pause it.</li>
        <li><span className="font-semibold">Heat line-ups:</span> Select a practice or qualifying heat that has not been called to see its line-up on the Next heat tab. The Move drivers tab shows every heat of the round, and "Move to…" beside a driver (or dragging the driver onto another heat) puts them in another heat, in every round where both heats are still waiting unless you untick that. Heats can end up different sizes.</li>
        <li><span className="font-semibold">Finals line-up:</span> Finals are calculated when you ask. When the last qualifier ends, race control (for race directors and admins) shows a finals line-up screen instead of the cockpit: calculate the finals, change who is in each final on that one page, then click "Confirm line-up and go to race control" to bring back the cockpit and Call Grid. Calculating again later brings the screen back. In the cockpit, select a final that has not been called, check "Cars per final" and click "Calculate finals", or "Calculate finals for all classes" to do every class that is ready at once (each class's default cars per final). Until a final is called you can move or swap drivers between finals and up and down the grid; "Recalculate finals" starts again from the qualifying result and replaces hand changes.</li>
        <li><span className="font-semibold">Print:</span> The Print link in the top bar opens the print centre for round summaries, final results and the meeting pack. A finished race has its own Print button for the heat result.</li>
        <li><span className="font-semibold">Auto run:</span> Press "Go" in the Auto run panel (or tick "Switch on by itself when a race is started by hand", which is off unless you tick it) and each race is called, counted in and started after the gap you set, with no one pressing anything. "2 min", "60s", "30s" and "10s", or a number of seconds typed in the box and set with "Set", bring the next start forward and "Stop" switches it off. The gap and tick boxes save by themselves, on the event. It holds after the last qualifier so you can check the finals; press "Resume" to carry on.</li>
        <li><span className="font-semibold">Link unknown transponder:</span> If a transponder is detected but not linked to an entry, a badge appears with a "Link to entry" button — resolve it during the race. A suggestion such as "possible: Dave Smith" appears beside the number, and "Possible owners" in the dialog has a Choose button for each driver who can be linked. A driver who has already crossed the line in that race is refused: a transponder is never changed during a race, so check which car is carrying the number.</li>
        <li><span className="font-semibold">Driver in the wrong heat:</span> If the transponder belongs to a driver who is in another heat, a red list under the live results names them and their own heat. Their passings are not counted until you press Approve (adds them to this race and credits their laps) or Disapprove (keeps them out); Disapprove all clears the lot.</li>
        <li><span className="font-semibold">Jump to race:</span> Select a pending race while another is active and click "Jump to this race" to skip ahead in the run order.</li>
        <li><span className="font-semibold">Corrections after the finish:</span> A finished race&apos;s result is rebuilt when a penalty or lap correction is recorded for it, so results pages, championship points and the download all show the corrected order. For an event imported from RaceHub, a corrected result is queued to be sent again.</li>
        <li><span className="font-semibold">Boards for screens:</span> Spectators need no login. Open /boards/now-next (the line-up and what is next), /boards/live-race (live timing and the position chart) or /boards/results (the last finished race) on a TV, /boards/view/NAME for a screen built under Admin, Custom Views (including driver cards with headshots for the commentator), or /boards/overlay as a Browser source in OBS. Admin, Overlay Designer builds the overlay address with a preview. The Race Meeting Guide lists the options.</li>
        <li><span className="font-semibold">RaceHub:</span> When the club is connected to RaceHub, the status bar shows RACEHUB linked, unreachable, key refused or problem, and how many results are still waiting to send. Hover for detail. RaceHub being down never stops racing; results wait and go when it is back. Hidden when the club does not use RaceHub.</li>
        <li><span className="font-semibold">Live feed:</span> When the club has a live feed relay set up, the status bar shows LIVE FEED next to the decoder. Turn on "Send this event" so people away from the track can follow each race; racing carries on as normal if the feed drops out.</li>
      </ul>

      <div className="mt-4 rounded-md bg-muted p-3 text-sm">
        <p className="font-semibold mb-1">Common mistakes</p>
        <p>
          The Start button only appears once the race is in Grid state — you must click
          "Call Grid" first. When the race is over, click "Finish Race" to save its result (it asks first unless every car has taken the flag).
          If a race shows Stopped, use "Resume Race" to continue, "Finish Race" to end it
          there, or "Abandon" to discard it. Bump-up promotions are shown as a toast notification
          after a Final finishes — always check the grid before starting the next final.
        </p>
      </div>

      <GuideLinks meeting doc="screens-and-printouts" />
    </div>
  );
}
