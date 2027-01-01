# R135 Wave I isolated gameplay patch

Applied to exact R134 SHA-256 `eef24d543946fce892ff98c0a23fd43d8f3bea1d45d336d244236d8775539038`.
Candidate `CopiMine-R135-wave1-candidate.jar`, SHA-256 `df94a81bb2a4ae79affcf3900fa80bd7d6defa7bbeba4bf8914d477ab1a32c0c`.
No production or installed-client changes; do not install this isolated candidate independently of the final integrated release.

## Root cause and changes

Wave I's one unique shard-bearing elite was intentionally spawned by WaveOneRitual.sequential. Escorts are spawned in WaveOneRitual.begin using WaveOneScene.escortCount, and ChargePursuit.update spawns hunters using WaveOneScene.huntCount. Multiply the **total formation including the single elite** by five without making more shard-bearing elites: escorts = min(80, 5*(legacyEscort(active,cycle)+1))-1. Hunters = min(60, 5*legacyHunt(active,cycle)). Both take actual currently alive, admitted, nonspectator event participants from RiftService.bossPlayers(), not an offline roster or a configured planned size. No active players: no additional mobs. Caps are 80 formation and 60 hunters (at most 140 per stage if simultaneous groups overlap). Existing spawn placement checks/attempt limits, staggered hunt spawn cadence, pathfinding, AI, HP, damage, three genuine shards/deliveries and 300-tick hold duration are unchanged. Stage 1 solo: 5+1 -> 29+1 formation and 4 -> 20 hunters. 10 active stage 1: 14+1 -> 74+1 and 12 -> 60. At larger parties/stages the safety cap may limit exact 5x.

The separate Fabric AFTER_DAMAGE callback in RiftServer.lambda$onInitializeServer$2 explicitly removed the player's hold and stopped item use. The precise one callsite is removed; the damage itself still occurs. Do not remove RiftService.interruptChargeDelivery, which is still used by disconnect handling. Existing tick validity, possession, genuine origin, release, death, spectator, range and dimension checks remain intact.

## Native test-first evidence

All tests use real Minecraft server 26.4 / Fabric, real entities, signed embedded peers on a disposable flat lab and no client UI. Healing/positioning isolated QA actors is solely to exercise the mechanism, not proof of combat balance. Trial uses actual primary entity's hurtServer and genuine player pickup, actual ChargeItem.use and releaseUsingItem (no artificial ledger progression).

* `baseline-1-v4/trial.log`: R134 fails ESCORT_COUNT_5X (5 instead of 29), HUNTER_COUNT_5X (4 instead of 20), DAMAGE_DOES_NOT_CANCEL (real hit at 19t, hold zero). Unique shard + manual release + range cancellation pass. Earlier v1–v3 attempts were fixture correction (wrong smoothed tick API/assumed center instead of native configured core); not counted as evidence.
* `fixed-1-v1/trial.log`: all 8 PASS, RC=0, 29 escorts+1 elite, 20 hunters, 30 real damage events, completion exactly 300 ticks, ledger 1. Mean smoothed MSPT 2.477, peak 34.065.
* `fixed-10-v1/trial.log`: all 8 PASS, RC=0, 74 escorts+1 elite, 60 hunters, 20 actual damage events including 4 generic direct hits, completion exactly 300 ticks, ledger 1. Mean smoothed MSPT 3.057, peak 10.039. Isolated lab performance only, not a production load benchmark.

## Files and integration

Exact ZIP diff from unmodified R134: CHANGE `me/copimine/fabric/RiftServer.class`, `me/copimine/fabric/event/ChargePursuit.class`, `me/copimine/fabric/event/WaveOneRitual.class`; ADD `me/copimine/fabric/event/WaveOneHordeBudget.class`; REMOVE none. All other entry payloads byte-identical. `changed-entries.txt` lists immutable hashes and names.

Server helper source: `src/WaveOneHordeBudget.java`. ASM build source: `buildtool/PatchWaveOneHorde.java`. Only target-specific replacement in WaveOneRitual.begin and ChargePursuit.update plus exact removal in damage callback. Other method instructions/ABI remain, enabling safe integration with simultaneous visual changes in WaveOneRitual.tick. **Do not overwrite the whole WaveOneRitual.class over the visual release**. Instead apply scoped patch over the already-merged visual / other candidate:

```powershell
$jdk=$env:QA_JDK
$lab=$env:QA_FABRIC_LAB
$sql=$env:QA_SQLITE_JDBC
$alch=$env:QA_ALCHEMY_JSON
python -X utf8 patch_jar.py --integration --base "<visual-or-merged-input.jar>" --out "<new-combined-output.jar>" --jdk "$jdk" --lab "$lab"
```

Omit --integration to require exact original R134 hash. Every callsite is checked for expected owner, method, descriptor and unique occurrence; mismatch fails closed. Rebuild on a different file, never in-place.

Native replay on final integration input (members 1 and 10; unique --name):

```powershell
python -X utf8 -u run_wave1.py --jar "<integrated-R135.jar>" --jdk "$jdk" --lab "$lab" --sqlite "$sql" --alchemy "$alch" --name combined-native-1 --members 1
python -X utf8 -u run_wave1.py --jar "<integrated-R135.jar>" --jdk "$jdk" --lab "$lab" --sqlite "$sql" --alchemy "$alch" --name combined-native-10 --members 10
```

Expected final `W1_SCALE_PASS members=N failed=[]` and exit 0. No graphical client, live world, prod or GitHub mutation in this task.

## Final integration retest

Exact final integrated release `CopiMine-R135-26.4.jar` SHA-256 `8673528d4ebf51780b9c7298d25a607afc2e68da241ef41d421c26a4f23dd403`, confirmed identical before and after each run. Both native tests completed with RC=0 after normal shutdown:
- `final135-native-1/trial.log`: PASS 8/8. 29+1 formation, 20 hunters, 30 real damage events, 300 ticks, 1 receipt, mean smoothed MSPT 2.321 peak 9.817.
- `final135-native-10/trial.log`: PASS 8/8. 74+1 formation, 60 hunters, 19 real damage events (+5 direct generic within total), 300 ticks, 1 receipt, mean smoothed MSPT 4.176 peak 13.327.
