# R135 scoped wave reset (`/cmend wave clear`)

Base exact R134 SHA-256: eef24d543946fce892ff98c0a23fd43d8f3bea1d45d336d244236d8775539038
Overlay v2 SHA-256: de53ec4bff92cd0623f62f47346950fbff47b2ccf7ea0a0ada8bd04d76ab1f42

## Semantics

* Uses the existing /cmend administrator permission and authenticated session gate; unauthenticated OPs and ordinary users cannot reset an active wave.
* For WAVE_1..WAVE_7 only. Pauses the current attempt in RECOVERY_REQUIRED and durably records the requested wave before despawning anything. Zeroes only current-wave objective counters and receipts. Preserves the attempt generation, official/test flag, roster, paid reward keys and preceding wave data. Does not stop the event, restore its world, modify admissions or grant rewards.
* Cancels existing wave controller objects (personal spectres/afterlife, portal, obelisk, fog, siege, trials), scoped elite cast receipts, W1 ritual scene/charge channel, and explicit same-generation actor/item ownership. No broad entity purge, no player potion wipe, no authored block writes. Foreign generation entities, ordinary items and blocks, guardians/statues, and inactive/boss/intermission stages are untouched.
* Repeat clear while paused is a no-op. /cmend wave N (the same wave) or /cmend resume restarts using the original signed ArenaPhaseBridge lease checks, rather than the old admin test jump's full cleanup. Existing native resume first clears any old scoped actors, then recreates the active wave and removes the pause marker atomically with the successful checkpoint. If persistence fails, marker is retained for safe retry.
* Existing event-owned BlockJournal is preserved byte-for-byte; scoped retry uses the same in-process journal, or reattaches the existing V2 world ownership receipt without placing/removing blocks if the runtime pointer was lost. Unknown, changed, foreign or inaccessible journal cells fail closed; no speculative restoration.
* Explicit legacy jumps to different test waves retain their existing semantics; a cleared official run must be resumed rather than silently converted into a test attempt by a different /cmend wave N. Existing wave VI disabled policy remains unchanged.

## Exact binary diff

Changed only:
- me/copimine/fabric/event/CmEndCommands.class
- me/copimine/fabric/event/RiftService.class

Added only:
- me/copimine/fabric/event/WaveClear.class

All 3920 remaining R134 ZIP entries byte-identical. No assets, mixin configuration, client protocol or other class changes. `PatchWaveClear.java` modifies only existing registration/help and the native resume cleanup/save/journal assignment and legacy wave cleanup call sites, not wave gameplay methods.

## Build and regression

Build into a NEW output path with JDK 25 and an authorized Fabric 26.4 lab:

    python build_wave_clear.py --base R134.jar --jdk JDK25 --lab FABRIC_LAB --out clear-v2.jar

Native isolated Fabric regression (signed synthetic loopback peers only; no existing test/prod world or user client):

    python run_native.py --jar clear-v2.jar --jdk JDK25 --lab FABRIC_LAB --sqlite SQLITE_JDBC.jar --alchemy SYNTHETIC_ALCHEMY.json --name isolated-waveclear

The runner builds a fresh disposable world and synthetic square test arena. Fixtures are in tests/; FixturePeer.java performs signed loopback attestation, PersonalWaveReviewServer.java provides the existing synthetic arena/peer harness, WaveClearTrial.java tests authorization, exact wave ownership, durable reset and native restart. The copied build.py provides the compiler helper only; use build_wave_clear.py for the release overlay.

Baseline R134 failed on absence of /cmend wave clear. Overlay v2 passed the native W1 clear/repeat/restart suite (exit 0), including unchanged ownership journal bytes and same attempt/generation/paid keys. The first experimental v1 is not a release candidate because it incorrectly refused the legitimate existing journal on resume. No production or user's installed client modified by this task.


## Integrated release verification

Integrated R135 SHA-256 (before and after the native regression):
8673528d4ebf51780b9c7298d25a607afc2e68da241ef41d421c26a4f23dd403

Fresh native Fabric server, exit 0:
- W1: signed guest denied, unauthenticated OP denied, authorized clear and repeated no-op, durable checkpoint, unrelated entity/block/item preserved, ritual tasks and wave charge removed.
- Restart: a new native carrier UUID in the same attempt, exact prior ownership journal bytes and same object preserved.
- Disk reattach: dropped only the process-local journal pointer in the disposable test, restored the pre-existing V2 ownership receipt in memory, bytes unchanged; pause marker retired on successful native resume.
- W2: real native personal-wave actors cleared; active-wave personal receipt keys reset; previous W1 delivery progress, roster, generation, official flag and paid keys preserved; repeat reset and native resume succeeded.
- Idle, boss with a real Guardian witness and intermission were all no-ops.
- Final marker WAVE_CLEAR_PASS.
