import { GuideLinks } from './GuideLinks';

export function DecoderHelp() {
  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        The Decoder page tells RCTC where the decoder (an AMB decoder, or an OpenStint decoder) is on the venue network. RCTC connects to
        it directly, and reconnects on its own if the link drops. Race control shows whether the
        decoder is connected in its status bar.
      </p>

      <ul className="mt-3 space-y-1.5 text-sm">
        <li><span className="font-semibold">Decoder Host:</span> The decoder&apos;s IP address on the venue network, or &quot;localhost&quot; when you are trying the app out with the simulator.</li>
        <li><span className="font-semibold">Protocol:</span> Choose RC4 for decoders with firmware below 4.5, which is what most clubs have, or OpenStint for an OpenStint decoder. The port fills in from the protocol; change it only if your decoder uses another.</li>
        <li><span className="font-semibold">Test Connection:</span> Click it after entering the details. It tries what is typed in the form, whether or not it is saved yet, and reports Connected once the decoder is sending.</li>
        <li><span className="font-semibold">Save:</span> Click &quot;Save&quot; to keep the details. A test on its own does not save them.</li>
      </ul>

      <p className="text-sm text-muted-foreground">
        <span className="font-semibold">Split decoders</span> (below the connection) are extra decoders round the track
        for sector times. Give each a name, its address, a split number (1 is the first after the start/finish line) and
        a clock offset in milliseconds if its times run early or late. The status shows whether it is connected right now.
        Leave the list empty and nothing changes.
      </p>

      <div className="mt-4 rounded-md bg-muted p-3 text-sm">
        <p className="font-semibold mb-1">Common mistakes</p>
        <p>
          Never connect RCTC and another timing program (such as RCResults) to the same decoder at
          the same time; one of them may quietly stop receiving laps. Close the other program
          first. The decoder guide has more on hardware and the simulator.
        </p>
      </div>

      <GuideLinks admin doc="decoder" />
    </div>
  );
}
