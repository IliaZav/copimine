# CopiMine API v1

Loopback-only read API for the website and Discord bots.

- Bind address: `127.0.0.1` (never expose the admin API to the internet)
- Default port: `25841`, override with `COPIMINE_FEED_PORT`
- Public token: `COPIMINE_FEED_TOKEN` (at least 32 chars), header
  `Authorization: Bearer <token>`
- Private operations use `COPIMINE_PRIVATE_TOKEN` on `/api/v1/private/*`.
  Private profiles are unavailable until account linking exists.

Every response is JSON. Success responses use an envelope:

```json
{"schema":1,"updatedAt":1797487570086,"data":{}}
```

Errors use `{"error":{"code":"NOT_FOUND","message":"...","status":404}}`.
Only `GET` is accepted. Each client IP is limited to one request per second.

## Public routes

| Route | Snapshot |
|---|---|
| `/api/v1/health` | process health, no token required |
| `/api/v1/server/status` | online count, world, dimensions, event phase |
| `/api/v1/server/statistics` | alias of server status |
| `/api/v1/players/{uuid}` | last published online state for that UUID |
| `/api/v1/players/{uuid}/profile` | alias of the player snapshot |
| `/api/v1/economy/statistics` | committed AR transfers over 24h |
| `/api/v1/economy/leaderboard` | top ten public balances |
| `/api/v1/elections/current` | phase, cycle, round, turnout, president |
| `/api/v1/elections/candidates` | public candidate names/programs |
| `/api/v1/elections/results` | public results in the finished state |
| `/api/v1/elections/history` | previous cycles (once published) |
| `/api/v1/president/current` | current president and term end |
| `/api/v1/events/current` | current official event phase |
| `/api/v1/events/end-rift` | End Rift summary |
| `/api/v1/events/end-rift/leaderboard` | End Rift winners (when published) |
| `/api/v1/artifacts` | native artifact catalogue |
| `/api/v1/worlds/status` | dimension access and border |

## Privacy

Individual ballots, password hashes, bank PINs, account credentials and
arbitrary commands are never stored in the API cache. The feed reads only
immutable snapshots published by trusted server modules; it never executes SQL
on request and never invokes Minecraft commands.

## Webhooks

Set `COPIMINE_WEBHOOK_URL` and `COPIMINE_WEBHOOK_SECRET` (at least 16 chars).
Events are sent asynchronously as JSON with:

- `X-CopiMine-Event: <event name>`
- `X-CopiMine-Signature: sha256=<hex HMAC-SHA256 of the raw body>`

Supported event names include `player.joined`, `player.left`,
`bank.transfer.completed`, `election.opened`, `election.voting.started`,
`election.finished`, `president.changed`, `event.started`,
`event.wave.changed`, `event.boss.phase.changed`, `event.completed`.

Consumers must verify the signature and deduplicate by `(type, sentAt, data)`
because delivery can be retried by an operator.

## OpenAPI and examples

- `docs/api/openapi.yaml` — machine-readable contract
- `examples/discord_bot.py` — Python read-only Discord bot client
- `examples/site_client.ts` — TypeScript client for the CopiMine site
- `tools/tests/test_api_contract.py` — contract and static checks