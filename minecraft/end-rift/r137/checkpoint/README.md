# R137 Wave I charge checkpoint

Isolated candidate built from exact R136 SHA-256 `a074e59f2ba73ad57405183679b0e4e532fe110d30bb58e6d42f0e3347ab69c1`. Candidate `CopiMine-R137-checkpoint-candidate.jar`, SHA-256 `9025945b0545ad58e915ee0a72d1d1964bf137958a17b559d959c9864c4e48d0`. No prod, installed client, or GitHub mutation.

## Behavior
- Original EventHud is precisely 4 divisions ×75 ticks (300 ticks/15 seconds). Previously it read transient LocalPlayer.getTicksUsingItem and the server deleted the whole hold on release/range error.
- Progress now comes from the authoritative server. Releasing at 90t saves 75t; leaving range after another 90t saves 150t; 225t is third checkpoint. Resume same genuine shard + holder + exact core UUID + generation, never on a new shard or run.
- Incomplete division is discarded. Paused hold is absent from the active tick set, so progress cannot advance without an actual valid charge. No change to 300-tick total, unique genuine item validation, range, line-of-sight, damage, ledger or delivery.
- Only valid holder pauses preserve checkpoint. Death and logout explicitly remove; paused checkpoints pruned on every Wave I charge tick if correct genuine origin no longer in owner's inventory, invalid participant/level/life, core/generation mismatch. Wave cleanup/clear/reset calls existing clear() which now clears both maps. Completing removes checkpoint and existing ledger still consumes exactly one item.
- Existing Protocol.State.flags low four bits are unchanged. Reserved bits: 8..16 tick progress 0..300, 17 currently active, 18 checkpoint wire marker. Only WAVE_1 and FLAG_WAVE states get marker; all examined consumers use masks except an existing zero test, unchanged since flag8 already set. Original wire codec unchanged, no new channel or registry entry. Server publishes each active HOLDING tick and existing periodic broadcast remains. Immediate begin/release snapshots. New HUD uses authoritative wire and stays visible with saved divisions while paused, even if not actively holding; older server falls back to original local use HUD.
- No changes to ChargeItem or anti-cheat.

## Red/green
- `baseline-native/trial.log`: exact R136 7 assertion failures incl. no paused wire/resume/checkpoint and 300 remaining ticks; first stage hold was knocked out of range before release in this initial fixture. Control existing actor, shard, damage and ledger paths still passed.
- `fixed-native-1/trial.log`: exact candidate native Fabric 26.4 signed embedded peer, genuine carrier death/drop/pickup and real ChargeItem.use/release, in isolated lab; fixture stabilizes near-core position during initial holds. PASS all 13, process exit 0. Held90→released75, 12 ticks idle remains75; wire tick75 with active=false; resumed75, range interruption→150; resumed150, remaining150 real ticks with 16 damage events, exactly one receipt/one consumed shard and subsequent cycle. No GUI rendering claimed.
- `CheckpointTrial.java`: standalone 12,289 assertions PASS, every boundary 0/74/75/76/149/150/151/224/225/226/299; full 300 exactly once; shift/phase flags preserve existing low flags, active/paused visibility; changed origin, core, generation, holder, stale possession, remove/clear invalidation.
- Native test's authentication fixture and network are isolated; real anti-cheat replay handled independently by other agent.

## Integration
`patch_jar.py` applies scoped ASM hunks only and compiles source. Existing ChargeChannel unchanged exact R136 required on integration, no overwriting other agent's ChargeItem. Rebuild over an integrated candidate only if its RiftService/EventHud callsites still match:
```powershell
$r='D:\Desktop\Copimine'
$q="$r\dot-r137-charge-checkpoint-20270102"
$jdk='C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot'
Set-Location $q
python -X utf8 -u patch_jar.py --integration --reference "$r\dot-grim-noslow-20270102\CopiMine-R136-registry-candidate.jar" --base "<integrated input>" --out "<new merged output>" --jdk "$jdk" --lab "$r\event-2612\lab" --client-jar 'D:\Games\CopiMine\versions\26.4\26.4.jar' --client-libs 'D:\Games\CopiMine\libraries'
python -X utf8 -u run_wave1.py --jar "<new merged output>" --jdk "$jdk" --lab "$r\event-2612\lab" --sqlite "$r\dot-grim-cloud-20270101\copimine-sqlite-jdbc.jar" --alchemy "$r\dot-grim-cloud-20270101\alchemy.json" --name integrated-native-1 --members 1
& "$jdk\bin\java.exe" -cp "<new merged output>" CheckpointTrial.java
```
Modified entries: EventHud, ChargeChannel + nested Hold/Progress, RiftService. Added CheckpointHud, CheckpointServer, CheckpointWire. All entries otherwise byte-identical.
Source-only publish: src/*.java, tools/PatchCheckpoint.java, patch_jar.py, build.py, run_wave1.py, tests/*.java, CheckpointTrial.java, README.md, optional entries manifest. No logs, worlds, binaries, or secrets.

Additional client model check: `HudWireTrial.java` and `run_hud.py` load actual EventHud class with JVM `-Xverify:all` and execute actual CheckpointHud helpers on 602 Protocol.State frames (0..300 active/paused). PASS; this verifies correct server progress mapping and visibility but not pixels on a graphical client. Add both source files to handoff. Run over integrated JAR with same `--jdk --lab --client-jar --client-libs` options as patch script and `--jar <integrated>`.

Reproduced RED again after the fixture stabilization using exactly the same test as GREEN: `baseline-native-stable/trial.log` exact R136. Native hold before=90, release=0, wire=0, resume=0, out-of-range checkpoint=0, versus GREEN 90→75, wire75, resume75, range150. This removes the initial fixture knockback confounder.
