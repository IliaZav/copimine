# End Rift Verification Log — 2026-10-31

Evidence only. Every number here was produced by a command in this worktree on
this host. Anything not measured is marked BLOCKED or NOT RUN, never assumed.

Worktree: `D:\Desktop\Copimine\copimine-source-of-truth\.worktrees\integration-20261030`
Branch: `codex/copimine-integration-20261030`
Baseline commit: `db1b732716915defec87db5169f83927e386f3d7`

## 1. Canonical spec re-verification

| File | Revision | Bytes | SHA-256 | Match |
|---|---|---|---|---|
| `D:\Downloads\COPIMINE_END_RIFT_WAVES_CANONICAL.md` | 2026-10-27.1 | 47126 | `6E1245B44A449A0EF1BAB9193606398660C68F6BB2DE7D7BB6082CC8CDE50CAF` | yes |
| `D:\Downloads\COPIMINE_RIFT_GUARDIAN_KAGUNE_CANONICAL.md` | 2026-10-27.1 | 51711 | `0C781E42E274A3F27762E0B568CC1D8FFD7DFD8623E5A0F1DEB65EA73A94AE50` | yes |

Both must be re-read and re-hashed after every compaction before further
spec-dependent work.

## 2. User work preserved

Backup directory (outside tracked source):
`C:\Users\zavod\AppData\Local\Temp\opencode\copimine-backup-20261031-133320`

| File | Bytes |
|---|---|
| `tracked.patch` (`git diff --binary` of all tracked modifications) | 180034 |
| `status.txt` | 3984 |
| `RitualPrisonerPlacementPolicy.java` | 1588 |
| `test_tab_online_word_plural.py` | 2599 |
| `BlackFogSafeVolumePolicy.java` | 3637 |

23 modified + 5 untracked files at backup time. `.serena/` and
`CopiMineClient/bin/` are never staged.

## 3. Baseline test run (before any repair commit)

```
python -m pytest -q -ra tests --basetemp=C:/Temp/cpm-baseline-1334 -p no:cacheprovider
5 failed, 2901 passed, 15 skipped, 124 warnings, 2 subtests passed in 782.54s
```

Failures (all release-provenance drift, master defect #6):

1. `tests/test_ci_release_job_contract.py::test_client_artifact_size_documentation_matches_the_profile_lock`
2. `tests/test_minecraft_migration_profile.py::test_profile_lock_matches_the_repeatable_current_client_build`
3. `tests/test_minecraft_migration_server_plugins.py::test_end_event_26_3_candidate_tracks_and_installs_the_real_target_jar`
4. `tests/test_minecraft_migration_server_plugins.py::test_active_26_3_plugin_directory_matches_the_unique_locked_inventory`
5. `tests/test_own_plugin_inventory_contract.py::test_inventory_tests_and_installed_hashes_are_real`

The audit's "752 selected / 2 failed / 136 passed / 2 skipped" figure does not
reproduce on this tree; the measured value above is the one that counts.

Skips recorded as host/environment limits, not passes:

- 2 × boss projectile cover (scenario intentionally inert)
- `COPIMINE_PROFILE_CLIENT_JAR` unset (1)
- `pwsh.exe` / PowerShell Core unavailable on Windows PowerShell host (4)
- GrimAC.jar fixture intentionally ignored (1)
- `COPIMINE_TEST_POSTGRES_DSN` unset (2)
- POSIX archive mode bits on Windows (1)
- file symlink creation unavailable on Windows (2)
- POSIX private-key permissions (1)

## 4. Installed artifact baseline and its repair

| Artifact | Before (audit claim) | Now (measured, reproducible) |
|---|---|---|
| Installed EndEvent jar | `440e081e…77d73a` | `d53f0997a8f555235e7484d1c733b1c7c70d5d809caf557a3f421453065b4141` (1 804 590 B) |
| Staged candidate | `51b412ff…643d2f4` (2 019 018 B) | same digest as the installed jar |

`build-plugin.ps1` writes `copimine-end-event/CopiMineEndEvent.jar` and copies it
straight into the staging server, but it never refreshed
`build/minecraft-26.3/plugins/jars/CopiMineEndEvent-26.3.jar` — the file the
lock actually pins. Every source change therefore left the pin measuring an
older build, and each re-pin recorded whatever stale jar happened to be on disk.
That is the real root cause of the changing digests, not a nondeterministic
build.

Measured, not assumed: two consecutive `clean` builds of the current tree
produce the identical artifact (1 804 590 B / `d53f0997…b4141`), so the pin is
now reproducible from source. The superseded digest stays in `replaceSha256`
(67 entries) so the installer can still recognise an older approved build
instead of treating it as unknown.

## 5. Repairs verified

Filled in as commits land. Each row names the command actually run.

| Repair | Command | Result |
|---|---|---|
| Wave 5: client accepts all five fog cycles | `gradle -p tools/minecraft-26.3/client test --tests '*EndEventBlackFog*'` | BUILD SUCCESSFUL, 11 tests, exit 0 |
| Wave 5: server wire cycle reaches 5 | `pytest tests/test_wave5_black_fog_adapter.py` | 16 passed, exit 0 |
| Active 26.3 client suite | `gradle -p tools/minecraft-26.3/client test` | BUILD SUCCESSFUL, exit 0 |
| Release pin / modpack provenance | `pytest tests/test_minecraft_migration_profile.py tests/test_ci_release_job_contract.py tests/test_minecraft_26_3_pack.py` | 111 passed, 2 skipped, exit 0 |
| Wave 5: safe-volume radius replaced by footprint mask (W5-017) | `gradle -p tools/minecraft-26.3/client test` | BUILD SUCCESSFUL, exit 0 |

### 5.1 Wave 5 cycles 4 and 5 were silently invisible (AUD-04)

**Reproduced on the current tree.** `BlackFogTimingPolicy.CYCLE_COUNT` is 5 and
the server emits `<dimension>|wave5|<cycle+1>`, so a full run sends
`wave5|1` … `wave5|5`. `EndEventBlackFogManager.validCycle` accepted only
`"1"`, `"2"` and `"3"`, and `apply` rejects a packet whose mode is invalid.
The client therefore dropped cycle four and five: the arena rendered fully lit
while the server had already applied Blindness/Wither and the safe-volume
damage rule. That is the "weak/missing fog" symptom from the user reports, and
it is a protocol-range bug, not a rendering-density one.

The stale expectation was pinned by its own test
(`acceptsOnlyTheOneBasedThreeCycleRangeInTheRuntimeManager`, which asserted
`wave5|4` must be rejected). Both the production check and that expectation are
now aligned with the five-cycle contract, and the wire test asserts the server
really reaches protocol cycle 5.

While fixing it, the new `rejectsNonNumericCycleWithoutThrowing` test failed
against the first draft: `Integer.parseInt` threw `NumberFormatException` on a
capability-invalid string, which would escape into the client tick loop. The
validator now rejects non-digits explicitly, so a foreign or corrupted bridge
payload is a refused packet rather than a client crash.

### 5.2 The legacy 1.21.1 client carried the identical defect

`CopiMineClient/src` ships a second `EndEventBlackFogManager` with its own
`validCycle`, and it had the same three-cycle range, so the 1.21.1 line hid fog
cycles four and five exactly like the 26.3 line. Its test
(`acceptsOnlyTheOneBasedThreeCycleProtocolRange`) even asserted that `wave5|4`
"must" be rejected. Both were corrected the same way, and the staged
`thirdparty/client-mods/CopiMineClient-0.1.1.jar` was rebuilt so the modpack no
longer ships the old behaviour.

**Trap found while rebuilding it (cost three builds).** Running the legacy
project with this repo's pinned Gradle 9.8.1 makes Fabric Loom 1.8.13 resolve to
"Finished remapping", exit 0, and then write a **261-byte jar containing only
`META-INF/MANIFEST.MF`** — no error, no warning, `BUILD SUCCESSFUL`. Every
class silently disappears. The same project on its own isolated Gradle 8.10.2
(`CopiMineClient/.gradle-dist/gradle-8.10.2`, the one `RunJavaPluginCi.ps1`
uses) produces the full 356-entry, 13 035 666-byte jar. Always verify the
**entry count** of a client jar, never just the exit code, and never build the
1.21.1 client with the 26.3 Gradle.

**Third trap — the one that actually kept CI red.** Three contracts compare
`thirdparty/client-mods/CopiMineClient-0.1.1.jar` to a fresh `remapJar` output
**byte for byte**. The legacy build never set `preserveFileTimestamps = false`,
so Gradle stamped every entry with the wall-clock mtime; each CI rebuild
differed at the first entry and the artifact could never match a committed
copy, no matter how carefully it was staged. The 26.3 client already had both
flags. Adding them to the 1.21.1 build makes the jar reproducible: two
independent clean builds on this tree produce the same 13 035 588 bytes and the
same SHA-256 `bc67cd22…`, and an independent fresh build matches the staged
jar exactly.

**Second trap.** `build_modpack.ps1` only re-stages the client jar when passed
`-SyncBuiltClient`; without it, it rebuilds the archive from whatever stale jar
is already staged and still prints matching hashes. Passing that switch alone
does not prove freshness either — read back the staged jar.

### 5.3 Wave 5 safe-volume occlusion (W5-017): radius removed, per-pixel mask still blocked

**Superseded.** The safe volume used to keep a uniform
`SAFE_VIEW_RADIUS_BLOCKS = 4.0` readable radius. That is exactly what W5-017
rejects: from safety a player read terrain well outside the safe footprint,
could look over the fog wall, and could see a second emerald island across the
fog. The radius constant is gone.

**What replaced it.** `BlackFogSafeVolumePolicy.maskFor(...)` now builds the
readable region from the exact published safe cells, expanded by a bounded
`SAFE_MARGIN_BLOCKS = 0.5` so an occupant standing on the footprint boundary
still reads the floor under their feet. Two properties follow:

- `SAFE_READ_DISTANCE_BLOCKS` is **derived** from the widest footprint the
  server can publish (`sqrt(2) * (3/2 + 0.5)` ≈ 2.83 blocks), not an independent
  view radius, and is asserted to stay **below** the old 4-block value;
- `SafeMask.aroundCamera(...)` narrows readability to the island the camera
  actually occupies via a bounded 4-neighbour flood fill. A second safe island
  is emerald too, so a mask that accepted any published cell would have cleared
  the view straight through the wall.

`EndEventBlackFogMixin` now resolves the current island from the published
emerald floors (bounded flood fill, `MAX_ISLAND_CELLS = 64`) instead of testing
one block column, and feeds that mask to `fogEndBlocks`.

**Still NOT a per-pixel world mask, and this cannot be closed by local effort.**
Measured against the pinned 26.3 client jar, not assumed:

| Fact | Evidence |
|---|---|
| Post-chain uniforms are resolved at `PostChain.load` from the JSON and the frame only receives effect **ids** | `GameRenderer.preparePostEffects(List<Identifier>)` |
| Only `minecraft:main` and `minecraft:entity_outline` are offered as external targets | `LevelTargetBundle.MAIN_TARGETS` |
| No depth target is exposed to post chains | `MAIN_TARGETS` contains no depth id; depth lives on `RenderTarget.getDepthTexture()` |
| Shaders get `ProjMat` (no inverse, no view matrix) and `Globals` (camera block pos/offset) | `shaders/include/projection.glsl`, `globals.glsl` |

Without a depth sampler and an inverse view-projection a fragment cannot
reconstruct the world-space point of its ray, so an exact per-pixel volume mask
is not reachable through the pinned post-effect pipeline. The honest status is:
**the W5-017 radius shortcut is closed; the per-pixel mask remains BLOCKED by
the available rendering API**, and it is reported as such rather than claimed as
implemented. Native visual confirmation of the new boundary is still required
(section 6).

### 5.4 Wave 7 Echo — owners now share one region (ECHO-005) — CLOSED in code

**Fixed on this tree.** `ECHO-005` requires a shared combat region with
server-enforced owner-pair rules and *no individual walls*. The Wave 7 Echo stage
used to build owner-local lanes with physical separators, opened only after two
adjacent duels had both completed. That geometry is gone:

| Change | Location |
|---|---|
| One shared region plan; lanes are starting points, not cells | `Wave7EchoDuelCellPolicy.sharedRegionPlan` |
| Region access for every admitted owner, Core column and outside excluded | `Wave7EchoDuelCellPolicy.allowsSharedRegionAccess` |
| Movement/teleport gates use the shared region, not per-owner lanes | `CopiMineEndEvent` `isNamedEchoCellLocationAllowed` / `...TransitionAllowed` |
| Owner and copy health checkpoints regroup only on leaving the region | `CopiMineEndEvent` `checkpointNamedEchoHealthChanges` |
| No separator geometry, no per-owner world mutation, no rollback tickets | `CopiMineEndEvent` `namedEchoDuelBarrierPlan` / `spawnRealitySplitBarriers` |
| `Wave7EchoDuelCellBarrierPolicy` deleted | `domain/` |

Isolation is unchanged where it already worked: `EchoCombatAdmission` admits
damage and effects only between a copy and its own original, and every admitted
owner still gets exactly one `DuelRecord` simultaneously (ECHO-001/ECHO-002).

Regression coverage: `tests/test_echo_realms_and_pairs.py` executes the
production policy over 1-20 owners (one lane per owner, adjacent lanes share an
exact edge, the ring is covered, invalid rosters rejected, neighbouring-lane
movement admitted, Core column and outside rejected);
`tests/test_wave7_echo_cell_barrier_runtime.py` asserts no separator is ever
planned, built or restored; the legacy cell tests in
`test_wave7_named_runtime.py`, `test_wave7_passage_commit.py` and
`test_wave7_single_room_hazard_journal_recovery.py` were updated with a written
reason (`ECHO-005` supersession) rather than deleted.

Still open for this item: native two-client evidence that the two groups cannot
see or interfere with each other (section 6).

## 6. Native visual verification

BLOCKED. No authorised Minecraft client session was driven during this pass, so
no screenshot or video evidence exists for any wave. Per the contract this means
every visual requirement is **unverified**, not passed.

## 7. Final gates

| Gate | Status |
|---|---|
| `python -m pytest -q -ra tests` | **2928 passed, 15 skipped, 0 failed** (573.49 s, exit 0) |
| `tests/RunEndRiftEventChecks.ps1 -JavaHome <pinned> -LegacyClientJavaHome <jdk-21>` | **passed**, exit 0 — "End Rift current local checks passed." |
| `scripts/minecraft/RunJavaPluginCi.ps1` | NOT RUN yet |
| Active 26.3 client tests/build | **BUILD SUCCESSFUL**, exit 0 |
| PostgreSQL migration/integration | BLOCKED (`COPIMINE_TEST_POSTGRES_DSN` unset) |
| `git diff --check` | checked before commit |

The 15 skips are host/environment limits, not passes: no `pwsh` on this host,
no `COPIMINE_TEST_POSTGRES_DSN`, no Windows symlink privilege, POSIX archive
mode bits and private-key permissions, the intentionally-ignored GrimAC
fixture, and the two deliberately inert boss-projectile cover scenarios.

## 8. Pass of 2026-11-03 (evening): visuals, minibosses, clones, Limbo switch

Everything in this pass follows one rule the user stated directly: the mechanics
must be readable from the screen, without a chat message explaining them.

**Boss spell visuals.** `BossSpellVisualCompositionPolicy` gives every authored
spell its own signature (hue, primary and accent particle, vortex turns,
telegraph sound, impact shape) instead of the previous index arithmetic that
produced arbitrary particle arrays. `renderAuthoredBossTelegraph` builds a
contracting three-strand vortex or a flat sigil, ignites a core in the last 20 %
and lets a hot colour bleed through after 55 %; `renderAuthoredBossImpact`
expands three shells with a vertical ring and eight radial spokes. Contact
strikes keep the precise animation-marker timing the probe in
`tests/test_boss_telegraph_runtime.py` pins.

**Boss animation.** `UserEndBossAnimationPlayer.blendTicks` plus
`RiftGuardianModel` clip blending replace the hard pose snap between clips
(eased weight, per-pair durations: dying 8 ticks, contacts 5, hurt 2, locomotion 6).

**Clones.** Echo clones now crouch and hop on a deterministic per-actor rhythm
while they approach and hold, using the same pose vocabulary as a real player,
so a copy reads as a player and not as a sliding statue.

**Minibosses.** `Wave7MinibossSteadinessPolicy` commits a heading for 14 ticks
and caps turning at 9 degrees per tick, so a miniboss no longer vibrates between
its own pathing decisions; hops only fire on the ground, one tick in four.
`Wave7MinibossScalingPolicy` makes health and damage grow with the frozen
admission roster. The curve is the register's own — `baseHP * (1 + 0.25 *
(players - 2))` — so a heavier body stays proportionally heavier instead of
every miniboss flattening to one flat step; a full twenty-player party still
stops at the 6000 ceiling, and damage stops at x1.90. The old ladder gave a
ten-player party the same 1000 HP skeleton as a two-player one. An interim pass
used a flat +260 per player, which the register does not allow: it grows the
body by a fixed amount rather than by a fraction of that body.

**Waves.** Teaching hints were removed (charge pickup/drop, core refusal, fog
approach and return to trial). Wave announcements and attack warnings stay,
because the user asked to keep them.

**Limbo test switch.** `/cmend test limbo on|off|spawn|status`. `off` clears and
discards every dummy immediately and refuses new ones until `on`; the mode
defaults to off so a test affordance can never leak into a real attempt.

**Gates for this pass.** pytest **2938 passed, 14 skipped, 0 failed**;
`RunEndRiftEventChecks.ps1` passed; `RunJavaPluginCi.ps1` passed; client
`test` + `jar` BUILD SUCCESSFUL, two clean builds byte-identical.
Plugin jar **1 933 303 B / `183b5911…`**; client **13 545 820 B / `f8830f80…`**.

**Still BLOCKED:** native visual verification (section 6). The user verifies the
look himself; nothing in this pass claims a visual requirement as passed.

## 9. CI red after the pass: the pinned client jar, measured instead of guessed

Five CI runs failed on "Build and verify pinned Minecraft 26.3 candidates". Every
one of them was the same client digest pin, and every local build agreed with
itself, so the pin looked stale while the build looked reproducible. It was
neither: the diagnostic added in `66ddeb49` printed the built size and digest,
and `938011c4` printed a per-entry fingerprint of the archive, which settled it.

**Measured cause.** CI and this machine built the same 494 entries, but sixteen
resource files were longer on CI by exactly the number of their line breaks.
Git checked them out with CRLF on the runner because no `.gitattributes` rule
decided their endings, while the same files sat in this worktree with LF. The
first delta was 110 bytes; after pinning `post_effect`, `shaders/post` and the
26.3 mixin config to LF, nine files that were awkwardly committed with CRLF in
the repository flipped the other way, for -23 bytes.

**Fix.** Those nine files were normalised to LF in the repository, which is what
they were always supposed to be, and `.gitattributes` now states the endings of
every resource that ships inside the pinned jar: this project's own files are
LF, the third-party shader sources under `shaders/program` stay CRLF because
that is how they are authored. The compiler output is pinned too — debug
information is fixed at `lines,source` instead of whichever level a machine's
Gradle metadata happened to leave behind.

**Result.** A clean local build now produces the same bytes as CI:
**13 473 841 B / `a863f980…`**. CI run 41725291218 on `a6be5193` is fully green
(`static-and-contract`, `migration-postgres-contract`, `java-plugins`).

**Deployed.** Plugin `1 933 303 B / 183b5911…` installed on production, backup
`/opt/copimine-backups/endrift-20261104T013959Z/`, service active,
`Done (44.177s)!`, 0 SEVERE/ERROR, phase=COLLECTING. The client mod in the Prism
instance is the CI-matched `13 473 841 B` jar and is the only client mod there.

## 10. Pass of 2026-12-05 (evening): the Wave 6 Ram's shed armour

**Measured cause.** `impact()` deleted the broken plate's `BlockDisplay` and
spawned three to six generic netherite shards at the middle of the Ram. The
plate that disappeared from the rig never existed as a body, so the break read
as a texture swap, the shards did not come from the joint, and the debris moved
on the old `.012*t²` drop with no floor.

**Fix.** The plate's own display becomes the physical piece. `RiftRamPolicy`
owns the seven joint sections, the outward kick plus a share of the charge's
momentum, gravity, the arena floor, landing and decaying skid, the tumble and the
hard `PLATE_DEBRIS_CAP`; `impact()` keeps the display and `updateDisplays()`
flies it. The surviving plates take a 12-tick chain shock whose phase and
amplitude depend on the section and on how many plates are left. The client adds
`RiftRamArmorAnimationPolicy` and `RiftRamArmorGeometry.animate`: a fresh break
knocks the survivors, the idle rattle grows with the lost plates, and every pose
is written absolutely from the authored rest values so frames cannot drift and a
reconnect resumes at the current stage without replaying a break.

**Verified.** `RiftRamArmorShedPolicyTest` (473 checks, compiled and run by the
gate) covers the section map, bounded launch, the arc and floor clamp, the
skidding limit, the tumble bound, the rotated-corner landing clearance and the
chain shock. Client JUnit is
**473 tests, 0 failures**, including `RiftRamArmorGeometryTest` (authored pose,
reaction bounds, no accumulation, settling, reconnect) and
`RiftRamArmorAnimationPolicyTest`. Targeted pytest is **204 passed, 3 skipped**.
The End Rift gate is `GATE_EXIT=0` with **156 passed, 2 skipped**, rerun after the
review fixes and reporting `RiftRamArmorShedPolicyTest: PASS (473 checks)`. The artifact
pins were rewritten together: server intermediate **3 242 507 B / `de5a31c0…`**
(329 history asserts) and client **30 914 801 B / `b699002e…`**. The owner then
added `e49f3110` (terrain/beats), `3d952266` (pin) and `98af0c91` (detached Ram
checks); their candidate is **3 245 623 B / `9f0342be…`** and the local pin now
matches it.

**CI.** Head `d70fe633` — run `47557190001`: `success` in
`static-and-contract`, `migration-postgres-contract` and `java-plugins`. The
owner's code SHA `98af0c91` passed in run `47551717655`, and the pre-review code
SHA `55f5ae9f` in run `47542310054`. The full End Rift gate also passed on the
merged owner tree (`GATE_EXIT=0`, `156 passed, 2 skipped`, 473 shed-policy
checks), and a clean rebuild reproduced the owner-pinned `9f0342be…` /
3 245 623 B byte for byte.

**Review.** CodeRabbit CLI (`0.8.2`, account `IliaZav`) reviewed the committed
armour change against `1061edcf` and returned three minor findings, all fixed
before the release commit: debris kept updating after the Ram died instead of
freezing mid-air; the landing height now uses the lowest rotated corner of the
plate rather than its centre; and a plate now detaches from the socket at the
accepted charge position instead of one frame behind it. The detached probes
were updated with the same seams (`plateWorldLocation`, `updateDebris`).

**Deployed.** Server `de5a31c0…` installed on production after the review fixes
(the first armour build `e5f139c0…` was superseded); backup
`/opt/copimine-game/backups/end-rift-jar-20261205T174458Z`; new boot `00:45:17`,
`Done (45.006s)`, `SEVERE|ERROR` count **0** after the new JVM started,
`systemctl is-active` → `active`. The deploy script's own window includes the
previous JVM's shutdown-window RCON error, so the new boot was verified
separately. The owner then deployed their pinned candidate `9f0342be…` at
`01:02:03`: boot `01:02:18`, `Done (46.480s)`, `SEVERE|ERROR` count **0**,
service `active`. The client jar `684aa52c…` (30 914 801 B) is installed in the
owner's Prism instance with the previous `36da066b…` saved as
`.backup-20261205-2301`.

**Still BLOCKED.** `NATIVE_BLOCKED` for the actual break, tumble and landing
frames; only the owner can capture them in his window. No visual requirement is
claimed as passed.

## 11. Pass of 2026-12-06: a telegraphed cannon volley could vanish

**Measured cause.** `RiftRamEncounter.advance()` returns early while the forge
rescue pulls the Ram out of a lava trench (`tick - forgeEscapeStarted < 48`)
before it reaches `tickTowerMechanisms()`. The global tick counter still
advances, so a cannon volley released inside that window skipped the exact
`age == CANNON_WARNING_TICKS` branch: the arming ring and smoke rendered, the
warnings were never released, no core was spawned and the volley reset silently.
A player saw a telegraph that could not hit.

**Fix.** Release is now a pure predicate, `WaveSixTowerPolicy.cannonReleaseDue(
age, armed)` (`armed && age >= CANNON_WARNING_TICKS`), and the runtime restarts
the flight clock (`cannonVolleyStarted = tick - CANNON_WARNING_TICKS`) when the
release is late. The core still flies its arc instead of landing invisibly, the
cleared waggle cannot fire twice, and an uninterrupted volley keeps its original
release tick.

**Verified.** `WaveSixTowerPolicyTest` is `PASS (56 checks)` with the new
predicate cases (inside the window, exact tick, `+1`/`+48` late, cleared waggle).
`test_end_rift_wave_six_tower_runtime.py` — **12 passed**, including a probe that
pins the late-release path and the flight-clock restart. The server-plugin
contract (`test_minecraft_migration_server_plugins.py`) is
**138 passed, 3 skipped**. The End Rift gate is `GATE_EXIT=0` with
**156 passed, 2 skipped** and `End Rift current local checks passed`. The jar
rebuilt from this tree contains `cannonReleaseDue` and its call site (`javap`),
and the pin was rewritten to **3 245 787 B / `357b6953…`** (331 history
asserts); `check_pins.py` matches on disk.

**Deployed.** `deploy_visual_20261205.sh 357b6953…`: local and staged hashes
matched, the previous `9f0342be…` jar was backed up as
`/opt/copimine-game/backups/end-rift-jar-20261205T231353Z`. The new JVM started
at `06:14:12` (server time), `Done (46.785s)` at `06:14:46`, installed
`sha256` is `357b6953…`, `SEVERE|ERROR` count **0** in the new log and
`systemctl is-active` → `active`. The deploy script's own window still prints the
previous JVM's shutdown `Done` and its RCON main-thread error, so the new boot was
verified separately from `logs/latest.log`.

**Still BLOCKED.** The cannon core's flight frames remain `NATIVE_BLOCKED`: they
need the owner's window. Nothing here claims a visual pass.

## 12. Cold-boot hazard-journal recovery (2026-12-06)

**Symptom.** The disposable sandbox kept an APPLIED `RIFT_PILLAR` journal after a
Wave 6 siege (612 cells, main-tower collider). A cold restart refused it:

```
END_RIFT_RAM_COLLIDER_RESTORE_PENDING event=c987a59e-... cell=55,81,42
  reason=chunk-unavailable
END_EVENT_STATE forced=RECOVERY_REQUIRED reason=RIFT_RAM_RESTART_COLLIDER_RESTORE_PENDING
```

The journal stayed `APPLIED` forever, so `HazardMutationJournal.prepare` rejected
every later hazard and the arena stayed stuck. Nothing actually survived in the
world: a sampled probe of 15 journal cells found **0 barriers**.

**Cause.** `recoverHazardJournal()` matched journal cells without loading their
chunks. On a cold boot no arena chunk is loaded, so every pillar cell looked
"unconfirmed" and the whole restore aborted.

**Fix.** Before the restore loop, load exactly the chunks that own `RIFT_PILLAR`
entries (deduplicated `world.getChunkAt(x >> 4, z >> 4)`). The owned set is
already bounded and validated, and the existing exact-match restore still decides
whether a cell may be touched. A `RuntimeException` downgrades to a WARNING and
keeps the old fail-closed behaviour.

**Verified in the sandbox.** Installing this jar and restarting the same world
produced:

```
WAVE_HAZARD_RECOVERED event=c987a59e-... generation=18 status=APPLIED restored=612 skipped=0
```

`cmend debug` now reports `journal=RESTORED entries=612`, and a probe of the
former collider cell `55,82,42` confirms there is no `barrier`. The event itself
still reports `RECOVERY_REQUIRED` with `RIFT_RAM_RUNTIME_MISSING_AFTER_RESTART`:
the live Wave 6 encounter cannot be resurrected after a restart, which is a
separate, intended fail-closed condition and needs an operator reset.

**Verified in the gate.** `test_end_rift_wave_six_runtime_contract.py` — 13
passed, including a new probe that requires the chunk load to precede the restore
loop. The full End Rift gate is `GATE_EXIT=0` with **156 passed, 2 skipped** and
`End Rift current local checks passed`. The rebuilt jar is
**3 245 973 B / `cdd9cb12…`** (repin: 332 history asserts, lock, inventory);
`check_pins.py` matches on disk, and the built class contains
`WAVE_HAZARD_RECOVERY_CHUNK_LOAD_FAILED`.

**Deployed.** `deploy_visual_20261205.sh cdd9cb12…` with local and staged hashes
equal to `cdd9cb12…`; the previous `357b6953…` jar is backed up as
`/opt/copimine-game/backups/end-rift-jar-20261206T065819Z`. The new JVM started
at `13:58:41` (server time), `Done (46.392s)` at `13:59:12`,
`SEVERE|ERROR` count **0**, `systemctl is-active` → `active`, and the session
restored as `phase=COLLECTING event=a6b5215d-…`. The deploy wrapper again printed
the previous JVM's `Done` line, so the new boot was verified separately from
`logs/latest.log`.
