# Civil currency and Last Seal armature · CopiMine Fabric 26.4

**Goal:** A mined, signed physical АР and its electronic balance unit convert both ways 1:1, and Guardian IV gains a dodgeable heavy slam with the artist's original Kagune rig and skin.

**Architecture:** Keep the tested 0.14.5 binary as a pinned base. Banking owns the existing cash reservation/receipt and its own terminal UI; other players can legitimately pass and deposit the settled bearer object. Shared strike packet and pose are common Java with no rendering authority; a dedicated server starts the one optional attack in the current `LastSealController` scheduler and uses the same curves/sweep that the client presents. Production world, combat baseline, already tested arena scene, paid CM, file and economy signatures remain out of scope.

**Scope and source:** Minecraft 26.4/Fabric Loader 0.20.1/JDK 25; base SHA-256 `c5f3c7f1685cc016c98f03f8ee87df0c90a953b542afcf633bec72b467e8a663` (0.14.5+26.4). Latest user instruction supersedes dated versions for the new Phase IV attack, not the existing guaranteed valid grab, defender roles or their exact lifecycle. Windows V7 is the canonical spec for agreed choices. Original art is the confirmed Kagune archive and equivalent imported runtime art, not the procedural 0.14.5 `last_seal_limb` palette.

## Bank acceptance

1. Authorized real mine and drop: silk touch, no Shift, one mined diamond ore yields one signed 1-АР item, vanilla diamond ore texture and cyan Cyrillic name. Electronics, payment and receipts never synthesize extra mineral units.
2. Deposit through the physical block and UI; authoritative website and terminal see +1. Trace insufficient balance and full inventory rejection before debit. After valid 1-АР withdrawal, balance 0 and exactly one signed note of value 1 received from bank, with a durable receipt and retry-safe UI. A pre-existing reserved note can be picked up here without another debit. Old shop pickup remains usable for older flows when explicitly chosen.
3. After cold restart one withdrawn item persists, it can be physically handed over and the recipient can redeem it once. Account invariant: note denominations + authorized balances + outstanding reservations = total legitimate issued, with transactions recognized once. Web state reads the same PostgreSQL authority as the terminal. Do not equate HTML rendering with verified financial processing.

## Art and heavy slam acceptance

1. Keep the actual drawn cube silhouettes/texture/UVs and authored feel; add a segmented art rig with exact signs (root, path tangent, twist continuity, keyframe endpoints), no movement change for existing attacks. Keep original input fingerprints/readme separate from venue/world credentials.
2. Server starts one heavy cast only during active IV; freeze selected origin/direction, show readable exact floor warning. Nominal timings: 28 ticks warn, 8 fall, 18 recover. Existing introductory 272 and victory 400 stay unchanged. Choose safe full or shortened support, no authority on different Y/floor, unloaded slots, invalid phase, spectators, non-negotiated or stale clients.
3. One shared centerline and radii, phase masks and sweep. Broad phase can collect candidates but true contact uses player's bounding box and same limb segment at the same time. Effects do not claim blocked/invulnerable targets. Once per UUID and cast, bounded hit/recovery, no terrain mutation. `START`/`CLEAR` share generation/cast ID/dimension, heartbeat is idempotent and expires; no reconnect resurrects an old cast.
4. Check pure geometry and useful boundary cases, dedicated local Fabric player trajectories (wait on centre, step aside, invalid floor/phase), and genuine client screenshots from the exact final assembly, not only hand-drawn previews or server logs. Distinguish the old cosmetic cinematics from the new math. Standalone and final-byte parity are reported precisely.

## Integration gates

- Separate reviewed path allowlists for bank, authority/wire, and renderer; empty/ambiguous overlays do not ship. Do not overwrite the old reproducible JAR. Verify no unrelated bytes changed (art/conversion exceptions only), meta entries are additions, bit-for-bit independent rebuild, exact output SHA announced.
- Preserve the original bank and old module builds and production safety gates. New site release only if site code changes are independently tested. Production/active Prism stay matched; real physical terminal/counter/tribune acceptance and live rollout window are still distinct from localhost.
