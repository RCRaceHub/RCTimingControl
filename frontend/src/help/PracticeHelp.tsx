import { GuideLinks } from './GuideLinks';

export function PracticeHelp() {
  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        The Practice Sessions page lists recent open-practice sessions, across all events. A session shows its event name only when it is linked to one. Practice timing
        runs on its own, apart from the event&apos;s run order, and does not count towards
        championship points. Each session shows its status (Idle, Running or Stopped) and how many
        consecutive laps its &quot;best laps&quot; figure uses.
      </p>

      <ul className="mt-3 space-y-1.5 text-sm">
        <li><span className="font-semibold">New Session:</span> Click &quot;New Session&quot;, give the session a name, and choose &quot;Laps to average (N)&quot;, from 1 to 20 (5 is suggested), and the pause that starts a new run (3 minutes is suggested). Under Event, pick the event whose entries should name the cars: the one event in progress today is preselected, and &quot;No event&quot; leaves every car unknown until you name it. Opened from an event&apos;s own Race Control, the session belongs to that event and there is no picker. On the session page, the Event box changes it later, even while the session is running; cars still showing as Unknown are then named from the new event&apos;s entries, and names you gave by hand are kept. A session started from a day plan&apos;s practice span keeps that event.</li>
        <li><span className="font-semibold">Open a session:</span> Click a session in the list. An Idle session shows &quot;Start Practice&quot;; a Running one shows &quot;Stop Practice&quot;. Start is greyed out while a race is running, because practice and racing share the decoder; it works again once the race has finished or been stopped.</li>
        <li><span className="font-semibold">Match from history (experiment):</span> With <em>Match practice drivers from history</em> switched on under Admin, Experimental, a car with no name is looked up in every driver&apos;s transponder list (past and upcoming events and earlier practice). One driver on record names the car with a Matched tag; several leave it Unknown with a count and a Choose button, and the naming box lists them most recent first. In a session tied to an event, a car not on the event&apos;s entries is tagged Not entered: it is still timed, and you can add the driver to the event or call them off.</li>
        <li><span className="font-semibold">Names on the table:</span> Each transponder is matched to the competitor who has it on an entry in the event (primary or secondary number) and shown under Racer by name. A number no entry uses is shown as its number with an Unknown tag, and an alert lists unknown numbers above the table. Click &quot;Name&quot; beside an unknown number to pick a driver who has raced before or type a new name. The name is saved with the session and also names that car&apos;s earlier laps; a new driver can be matched to an entry in a later event.</li>
        <li><span className="font-semibold">Reading the table:</span> Pos, Laps, Runs, Best Lap, &quot;Best N Laps&quot; (the best average over N consecutive laps within one run) and Last Lap. When a car is quiet for longer than the session&apos;s pause, its next crossing starts a new run and the pause is not counted as a lap. Cars are ranked by most laps, then by fastest best lap. A car&apos;s first crossing only starts its first lap.</li>
        <li><span className="font-semibold">Saying lap times:</span> Switch on &quot;Say lap times&quot; in the session header to hear each driver&apos;s name and lap time as they complete a lap; &quot;First names only&quot; shortens the call, and &quot;Speed&quot; (1.0 to 2.0) speeds it up. A transponder with no name is not called. With the experiment &quot;Quieter open practice calls when busy&quot; on, &quot;Step names down when busy&quot; appears: with more cars on track than the first count the call is the first name, and with more than the second it is the transponder number and the time. If many cars cross together, a call that has waited about 8 seconds is skipped rather than said late, and &quot;Silence&quot; stops what is being said and clears the calls waiting. The choices are kept on this browser, and the sound can be sent to its own output under Admin, Audio.</li>
        <li><span className="font-semibold">Day view:</span> Click &quot;Day view&quot; to add up a day&apos;s practice across all its sessions. Pick a date and the number of laps to average. A driver timed in several sessions is one row, with their sessions, runs, laps, best lap and best average; the average never spans a pause between runs.</li>
        <li><span className="font-semibold">Print Results:</span> Once a session is Stopped, click &quot;Print Results&quot; to open a printable sheet with the same columns, and use the Print button on it. &quot;New Session&quot; is offered there too.</li>
      </ul>

      <div className="mt-4 rounded-md bg-muted p-3 text-sm">
        <p className="font-semibold mb-1">Common mistakes</p>
        <p>
          Practice is not tied to a race entry, so any transponder the decoder hears while a session
          is running is recorded, including cars not entered in the event, and shown as Unknown.
          Make sure only drivers meant for the session are on track. A session with no event (the page says so beside the Event box) shows its
          drivers as numbers until you name them with the Name button. Practice sessions
          are run by race directors and admins.
        </p>
      </div>

      <GuideLinks meeting doc="user-manual" />
    </div>
  );
}
