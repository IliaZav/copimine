# R134 grief rollback isolated candidate

## Scope and evidence

Synthetic example: in a disposable flat test world, a fixture player places a door, carpet and double chest. Later, a controlled vanilla explosion damages part of that construction. R133 grouped ordinary placement with the subsequent destructive episode, so its automatic checkpoint could roll back legitimate construction rather than just the damage. Legacy explosion callbacks also missed some companion state and NBT changes. R134 separates the destructive episode and captures native side-effect mutations before they occur. Old ledgers with incomplete state cannot reliably reconstruct missing world history; never invent unknown state or test restoration in a live world.

## Changes

* Journal the first state and NBT of each actually mutated block within a native player or explosion action, including side-effect changes. Legacy callbacks defer to the scoped journal when present. Distinguish ordinary same-block state edits from placement. Do not write during rollback or record protected Rift cells.
* Auto-detect the latest significant destructive episode separately from construction, with a 15-second event gap and inclusive first destructive timestamp; preserve manual checkpoints. Use true current state/NBT to suppress already-repaired incidents. Full, unfiltered snapshots include RESTORE and UNDO chronology.
* Apply known exact states in controlled ordering without implicit neighbor updates or triggering new container drops. Reject unknown legacy block properties rather than inventing defaults. Rollback no longer reports success for unchanged or failed individual writes. Historical NBT recovery cannot recover previously unrecorded inventories; items already ejected/picked up in the original event are not tracked or removed by this patch.
* Hide the anti-grief HUD and schematic when the inspector's named blaze rod leaves the main hand; retain selection for resuming, reset on disconnect/new selection, and persist the UI toggle across frame refresh. Clear entirely with `/cmgrief clear`. The client was compiled, not launched; visual acceptance remains with the user.

## Verified in isolated native Minecraft 26.4 server

Exact R133 before patch: all four cases FAIL. Generated candidate: all four PASS in `fixed-native-v2/trial.log` (`GRIEF_R134_PASS cases=[]`). The test uses the real vanilla ServerExplosion interaction, not merely synthetic event rows, for door/upper half, floor/carpet and interconnected double chest. Checks original state of all six affected cells, both inventories (NBT), absence of repeated changes; auto split/idempotence, maintenance chronology and no additional item drops during rollback. The fixture is loopback-only, asserts a dedicated marker, launches no client and uses disposable worlds (never prod).

## Files and reproducibility

Build output `CopiMine-R134-grief-candidate.jar` (not tracked); `changed-entries.txt` lists exact binary diff (1 added, 11 changed, none removed); all other ZIP entries preserved unchanged. Source in `src` and `client`. Native test in `tests/GriefNativeTrial.java`, runner `run_native.py`. `build.py` verifies original SHA-256, compiles Java 25 against Minecraft/Fabric dependencies and patches only changed class families. `patch_engine.py` describes source transformation applied to base R130 engine; actual final patched source is included in `src` and should be used directly.

To re-run tests on the final integrated JAR from this folder, use a unique test directory (`--name`), and replace the candidate path as needed:

```powershell
$jdk=$env:QA_JDK
$lab=$env:QA_FABRIC_LAB
$sql=$env:QA_SQLITE_JDBC
$alch=$env:QA_ALCHEMY_JSON
python -X utf8 -u run_native.py --jar "combined.jar" --jdk "$jdk" --lab "$lab" --sqlite "$sql" --alchemy "$alch" --name combined-native-r134
python -X utf8 -u run_native_player.py --jar "combined.jar" --jdk "$jdk" --lab "$lab" --sqlite "$sql" --alchemy "$alch" --name combined-player-r134
```

Expected final marker `GRIEF_R134_PASS cases=[]` and zero exit. No file on the original user client or production was changed by this patch investigation. The candidate must be integrated/verified before coordinated client/server rollout.
