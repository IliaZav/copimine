# CopiMine / moderation and block audit

Server-only Fabric 26.4 layer. It does not replace existing CopiMine classes or add any HTTP route, client packet, permissions provider, or networking service. Builds are exact against the allowed parent JARs selected by `overlay.py`. Do not install on production on the strength of the targeted contract alone; verify the exact combined release and take the normal world backup first.

## Game interface

An authenticated Minecraft operator (vanilla `COMMANDS_ADMIN`) opens **`/cmadmin moderation`**. The chest menu uses ordinary Minecraft items as controls. It offers block history, a preview, case history and moderation shortcuts. Inventory clicks are not a path to obtaining the control items. Shortcuts fill in a command suggestion, never execute a punishment or rollback. The same permission and authentication requirements are rechecked on every server handler and every menu click.

- `/cmadmin moderation look`: inspect the block under the crosshair; `inspect x y z` also works for an empty position.
- `/cmadmin moderation preview x y z radius nickname-or-UUID minutes`: previews up to **32** cells within radius **0–12**. Use UUID from the history for an offline actor. The owner of that preview has 30 seconds to confirm the exact receipt. The approval is single-use, bound to the operator and world, and revalidates the last audit revision, material, loaded chunk, world border, adjacent blocks and collision against living actors; an active arena is protected. Other people's later edits veto rollback even when the visible material is now identical. If a batch fails after some non-conflicting writes (e.g. disk or plugin error), it reports the count instead of replaying automatically.
- History records native primary break/place, player UUID and current name, position, state and UTC. Changes via world commands, fluids, pistons or mod logic on already-known positions are unattributed touches, not assigned to a nearby person; they still veto stale receipts. This is not a historical backfill or a universal redstone/explosion event ledger.
- Current-boot changes only can be restored. Historical inspection survives restart; without native observation of offline world edits it is unsafe to offer old restoration. Simple building materials and approved oriented logs/pillars are supported. Chests and all storage/NBT, doors, redstone, unstable blocks and unsupported neighbor arrangements are inspection-only. Restoration never reissues item drops or copies inventory. There is no remote or automatic rollback.
- `warn`, `kick`, `tempban` (5–43,200 minutes), `ban`, `unban` require a reason. Online targets by exact account identity; offline controls accept a known UUID (player data or native current ban record). Operators cannot use the menu against themselves or other operators. Minecraft's own UUID ban list enforces regular bans, expiry, unban and future join denial. `cases` reads recent decisions without exposing IPs. No automated punitive policy is enabled or implied.

## Storage and deployment

The world-local `copimine-moderation/` directory is owned by the game process user and POSIX mode 0700 where supported. No schema migration, SQL credentials or API tokens are introduced; no external action is performed by these new controls unless a legitimate operator makes an in-game decision.

- `blocks.jsonl`: ordered `seq, time, key {dimension,x,y,z}, edit, actor, name, before, after, safe, related`. Plain JSON lines. Last 24 receipts per position used for inspection/plans, raw file retains earlier entries. Regular block receipts are flushed at least once per 20 ticks; restore intent and outcome are forced before and after each set.
- `cases.jsonl`: ordered `seq, time, caseId, actor, subject, subjectName, penalty, outcome, expires, reason`. Forced intent and outcome; a failure or interrupted intent requires human review, not retry. The native ban list is a separate file; command/writes are not represented as a cross-file atomic transaction.
- Cap: 16 MiB for block audit and 8 MiB for case audit. Out-of-cap/invalid/truncated logs stop the affected feature without erasing history or stopping ordinary gameplay. Plan retention/archiving offline before caps are reached. Do not copy real receipts into source, QA fixtures, issue attachments or chat.

## Build and verification

`bash build.sh EXACT_BASE.jar /absolute/path/to/CANDIDATE.jar` builds the isolated layer. The only modified inherited member is `fabric.mod.json`; its server entrypoint and mixin descriptors are appended. All other changes belong to `me/copimine/fabric/moderation/` or the new scoped descriptor. The command prints full SHA-256 + allowlist with a byte-level readback.

`bash native/run.sh CANDIDATE.jar EXACT_BASE.jar CANDIDATE_SHA256` runs a green, restart and original-baseline control. It opens only localhost in separate disposable saves with fictional players. It does not check visual rendering in a client, a live payment, abuse reproduced as an attack, or live promotion/demotion. The test scripts never run in a production copy.

Deterministic unit contract: `test/run.sh CANDIDATE.jar`. This verifies append, restart JSON replay, same-state newer revision, blocked/unattributed revisions and container limits.
