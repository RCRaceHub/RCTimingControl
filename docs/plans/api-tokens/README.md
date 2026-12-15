# Scoped API tokens and `ext/v1` (#750, #800)

Status: all four steps done and merged (#1074, #1078, #1079, #1080). Part of the third-party API tracker (#1056), now closed.

## What it is for

Outside tools that need more than the anonymous public data API (`/api/v1/public`, #1051): reading in a form made for
a tool, and two actions, screen messages and audio announcements. Each token has its own scopes. Tokens are made by an
admin, hashed at rest, revocable and audit-logged. Actions go through the same services as the screens.

## One switch for the whole integration point

`rctiming.public-api.enabled` (off by default) gates everything an outside system can reach: the public data API and
`/api/ext/v1`. While it is off:

- every `/api/ext/v1` address answers 404, whatever token it carries (a token is never even looked up);
- admins can still make, list and revoke tokens, so a club can prepare before switching on.

## Decisions (change any of them before step 2)

| Topic | Decision |
|---|---|
| Token form | `rct_` plus 32 random bytes, base64url. Shown once on creation, never again. Stored as a SHA-256 hex hash, like refresh tokens (it is a random secret, not a password, so no BCrypt). A short prefix is kept so an admin can tell tokens apart. |
| Presented as | `Authorization: Bearer rct_...` on `/api/ext/v1/**` only. A token never works on any other path, and an official's sign-in token never works on `/api/ext/v1`. |
| Scopes | `READ` (timing, results and state), `SCREEN_MESSAGE`, `AUDIO_ANNOUNCE`. A token holds any set of them. |
| Lifetime | Optional expiry date; revocable at any time; last-used time recorded (to the minute) so an admin can spot dead tokens. |
| Who | ADMIN only creates, lists and revokes. Every change is audited without the token. |

## Steps (separate PRs)

1. **Token core:** table, service, admin endpoints, the `/api/ext/v1` filter gated by the switch, and `GET /api/ext/v1/whoami`.
2. **Read surface (done):** `READ` mirrors the public data API under `/api/ext/v1`, with its own OpenAPI document and snapshot; `READ` endpoints under `/api/ext/v1` and their OpenAPI document and contract test (as for the public one).
3. **Actions (done):** screen messages and audio announcements, through the existing services, each its own scope.
4. **Admin screen (done):** make, copy once, list and revoke tokens in the admin UI; user guide.
