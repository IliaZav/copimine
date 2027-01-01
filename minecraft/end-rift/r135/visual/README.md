# R135 Wave I visual overlay (R134 base)

Base SHA-256 `eef24d543946fce892ff98c0a23fd43d8f3bea1d45d336d244236d8775539038`. Standalone visual-only overlay SHA-256 `a83321585c6ed18da639a3dbbb7531aa6e2e176679ee2e62776878da2f219d85`; 5 added classes, 5 modified, zero removed, every other ZIP entry byte-identical. See entries JSON.

## Asset provenance (no new artwork)
The original project artist normal and scream Enderman UV atlases, both 64×32, were found in the pinned input:
- `assets/copimineclient/textures/entity/end_rift_user_enderman.png`: SHA-256 `a9a154f232919627451431e3f3874c9e850f23e531eae2cfe2a4a9cc16edf447`
- `assets/copimineclient/textures/entity/end_rift_user_enderman_scream.png`: SHA-256 `94e5da3293de4c95ea975eddb9b24a62b816616d0eb7fbddf007c33f506563cd`

The two exact ZIP entries match the authorized prior release archives and the pinned R134 input. The earlier procedural infected/molt variants are not substitutes for the original atlases. The existing binary assets are not copied into this source-only release; there are no new pixels, external downloads or regenerated artwork. The SHA-256 values above establish asset provenance and can be verified directly against an authorized copy of the exact R134 JAR.

## Changes
- All actual first-wave carriers (the primary, ritual cohort and charge pursuit hunters) take the untouched original normal artist atlas. Primary's short impact (8 ticks) takes the untouched scream atlas. Other carrier forms remain legacy, non-W1 render path unaffected. Old MoltLayer and VeinLayer are kept byte-identical but unregistered; their private member/nest ABI is retained. The generic vanilla eye overlay is likewise used solely outside W1 so artist face pixels are not overwritten.
- The model applies sharp chest/head recoil/settle in 18 ticks, with the original vanilla arm gait and no extra arm raises. Vanilla Enderman geometry, UV and hitbox remain.
- The single native impact cloud is replaced with bounded vanilla End Rod and Portal fragments at the actual chest location, a compact ring and directional trail. Long residual cloud now ends at age 100 instead of 157, while the existing support pulse remains. Growth easing 60 → 18 ticks while the primary is still invulnerable; the final scale and collision/terrain safety guard are unchanged. No edits to WaveOneScene, phase timeline, spawn count, buffs, combat entry, damage, charge ledger or other waves' mechanics.

## Reproducible build and verification
```
python build.py --base EXACT_R134.jar --out NEW.jar --jdk JDK25 --lab FABRIC_LAB --client-jar MC26.4_CLIENT.jar --client-libs CLIENT_LIBRARIES
python verify_scope.py --base EXACT_R134.jar --jar NEW.jar --jdk JDK25 --lab FABRIC_LAB
python run_model.py --jar NEW.jar --jdk JDK25 --lab FABRIC_LAB --client-jar MC26.4_CLIENT.jar --client-libs CLIENT_LIBRARIES
python run_native.py --jar NEW.jar --jdk JDK25 --lab FABRIC_LAB --sqlite SQLITE_JDBC.jar --alchemy ALCHEMY.json --name UNIQUE_DISPOSABLE_NAME --members 1
```
Build accepts only the pinned base. The method-scope verifier compares exact R134 to the standalone visual overlay (only tick changes); the model/native runners accept the integrated JAR too. Native test runs exclusively in a newly-created disposable loopback Fabric 26.4 world with synthetic signed test peer, no live user client, world or account. Build tool patches one method of `WaveOneRitual.class` using guarded bytecode anchors; all original unrelated methods preserved. The complete final client renderer source is included.

## Evidence
- server/client javac PASS; ZIP integrity and unrelated entries verified.
- `W1_METHOD_SCOPE_PASS equal=35 changed=tick rendererLayers=1 archiveABI=true`: independent ASM text compare of every method; only tick changed. One registered conditional legacy eyes layer.
- `W1_VISUAL_POLICY_PASS samples=1768 arms=vanilla-only artist=exact normal/scream legacy=unchanged`: true EndermanModel/RitualModel arm angle and scale comparisons on all cycle/support/age samples, actual renderer texture selector (no OpenGL or game client).
- `W1_VISUAL_NATIVE_PASS age=220 growBy104=1.323 spark=1 reverse=1 portal=1 rim=8 trail=4 display=true support=true delivery=0`: actual native W1 intro, physical decorative shard and real outbound particle packets, real support buff, final scale reached by age 104, combat exactly age 220, zero free objective progress. Client visual in-world acceptance is distinct from these headless checks.

Do not commit game binaries, private worlds, player data, configs or private artwork copies. All artist assets are already within the authorized JAR and are unchanged.

## Integrated R135 verification
Exact integrated SHA-256 `8673528d4ebf51780b9c7298d25a607afc2e68da241ef41d421c26a4f23dd403`. Headless model trial exit 0: all 1,768 actual arm/model/texture samples passed. Native actual signed survival intro exit 0: at age 8 exactly 29 tagged escorts, all 29 received actual Speed + Strength, physical shard display disappeared at age 81, real particle packets received, final scale 1.323 by age 104, original combat release age 220, zero deliveries. Use `run_native.py ... --members 1 --expected-escorts 29 --out DISPOSABLE_QA_PARENT` for the integrated R135 (visual-only candidate uses expected 5). QA outputs are external to this source-only directory.
