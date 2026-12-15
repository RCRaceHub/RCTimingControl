# 15. Let an outside tool use RCTC (API tokens)

Part of the [walkthroughs](../walkthroughs.md), which follow one imaginary club through a race day on the demo data.

Wyvern RC Club wants its website to show the latest results, and wants a small box in the pits to put a message on the display screens. RCTC lets a tool do this with a **token**, a long secret the tool sends with each request, instead of an official's sign-in. It is optional and switched off until the club turns it on. Nothing about the screens, the live timing or the announcer changes when it is on.

Who can do it: an **admin** makes the tokens. Whoever builds the tool uses them.

## 1. Switch the integration on

1. In the data folder, create or open `application.properties` (see "Changing settings" in [installing.md](../installing.md)).
2. Add `rctiming.public-api.enabled=true` and restart the service.

While the switch is off, every address a tool would use answers "not found", even with a valid token. You can make tokens before you switch it on.

## 2. Make a token

1. Sign in as an admin and open **Admin, API tokens**. The page lists the tokens made so far and has the form for a new one.

   ![The API tokens page](../images/api-tokens-list.png)

2. Under **Make a token**, give it a **Name** that says who uses it ("Club website"), and tick only what it needs under **What it may do**:
   - **Read**: results, live timing, the schedule and championship standings.
   - **Screen messages**: put a message or a banner on the display screens, and take it down.
   - **Announcements**: have a race's announcer say a short line.
3. Optionally set **Stops working after**, so a token made for one season stops by itself. It ends at the end of that day.
4. Press **Make token**.

   ![Making a token](../images/api-tokens-make.png)

   The token is shown **once**. Copy it into the tool now: RCTC keeps only a fingerprint, so a lost token cannot be shown again, only replaced.

   ![The token, shown once](../images/api-tokens-made.png)

The list shows each token's first characters, what it may do, when it was last used and whether it has expired or been revoked. Give it a name and pick at least one thing it may do, or the button stays off.

## 3. Use it

The tool sends the token with every request:

```
Authorization: Bearer rct_...
```

Start with `GET /api/ext/v1/whoami`, which says which token the request carries and what it may do. The full list of addresses, with examples, is in the API description that ships with the app (`/api/v1/openapi/ext`), and ready-made TypeScript and Java clients are in the `clients` folder of the source.

A few things to expect:

- A token works only on `/api/ext/v1`. It means nothing anywhere else, and an official's sign-in means nothing there.
- Each token may make 120 requests a minute, and 10 a minute for the two actions. Beyond that the answer is "too many requests" with a wait time. For live data, a tool should subscribe to the live updates rather than ask again and again.
- A message put on a screen this way works exactly as if an official had used the Screens page. A screen that is off just reports that for that screen.
- An announcement is a short line (up to 200 characters) for one race. It is spoken only where an announcer page for that race is open, in the browser's own voice.

## 4. Check what it did, and stop it

- Every action a token takes is in **Admin, Audit log**, under the token's name.
- If a token leaks or the tool is retired, press **Revoke** on its row and confirm. It stops at once.
- The public results pages (`/api/v1/public`) need no token. They are read-only, show the same names the spectator boards show, and hide meetings that are still drafts. They sit behind the same switch, so they are "not found" until you turn it on.

---

[← 14. Run a Reedy meeting](14-reedy-formats.md) · [All walkthroughs](../walkthroughs.md)
