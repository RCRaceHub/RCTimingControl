export function ApiTokensHelp() {
  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        An API token lets an outside tool, such as a club website, a stats program or a stream overlay, use RCTC
        without an official&apos;s sign-in. Nothing here is needed to run a race. It is off by default.
      </p>

      <ul className="mt-3 space-y-1.5 text-sm">
        <li><span className="font-semibold">Scopes:</span> Give a token only what the tool needs. Read lets it read events, races, results and live timing. Screen messages lets it put a message or banner on the display screens. Announcements lets it have the announcer say a line for a race.</li>
        <li><span className="font-semibold">Copy it now:</span> The token is shown once, when you make it. The app keeps only a fingerprint, so a lost token is replaced with a new one, not recovered.</li>
        <li><span className="font-semibold">Expiry:</span> An optional last day. After it the token stops working by itself.</li>
        <li><span className="font-semibold">Revoke:</span> Stops a token working at once. It stays in the list marked revoked, with when it was last used, so you can tell which tool it belonged to.</li>
        <li><span className="font-semibold">The switch:</span> Tokens work only while the integration switch is on in the app&apos;s settings file. While it is off, tools get &quot;not found&quot; whatever token they send. You can still make and revoke tokens while it is off.</li>
        <li><span className="font-semibold">Audit log:</span> Making and revoking a token, and every message or announcement a token sends, are recorded in the audit log, never the token itself.</li>
      </ul>
    </div>
  );
}
