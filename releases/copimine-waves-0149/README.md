# CopiMine 0.14.9 · End Rift wave source layers

Five independently scoped layers for Minecraft **26.4 / Fabric Loader 0.20.1 / Java 25**.
This is a source and regression-test handoff, not a production deployment or a claim that
the older root source tree alone reproduces the released mod.

- Repository base: `9f6db99777e99d15a54149f6eb7565fa4931ef21`.
- Exact CopiMine 0.14.8 input JAR SHA-256:
  `8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df`.
- Tested combined 0.14.9 JAR SHA-256:
  `d0d211bff1b51ce442f050a9b5d467a637348f7a02ddbdff3bf42e2e75312e02`.
- `entry-audit.json` pins every modified member and the additive mixin registrations.
  No original entries are removed. Runtime JARs, game worlds, credentials and production
  tooling are not included.

| Layer | Behavior and visuals | Verification |
|---|---|---|
| `wave12/` | I retains valid charge progress after duplicate native START, still cancels when obstructed, and uses four low quartz bands for the owner. II keeps a native corpse when the rupture has no scene receipt; uses a narrow ash crescent with integer-clock scene timing. | Native I passed actual carrier delivery, wall denial and exactly one consumption. Native II passed the legacy-corpse path, reconnect pose, private scene, roof clipping and no explosion/damage before release. |
| `wave34/` | III allows capture only for the current client session with the typed portal scene. Dark membrane, thin antialiased edge; IV commits to one session at charge, aims at that player's current position at release and validates terrain/witnesses. Warm charge and cool parry are easier to distinguish. | Standalone III: all three portals, 100-tick hold, 36 opening and 44 closing, holder resets, Giant and helper behavior; untyped capture denied. IV: exact 0.14.8 reproduces retargeting; combined 0.14.9 keeps the locked target, honors walls and floors, reflects all 9 shots, destroys 3 obelisks and clears the scene. III shader passed all four Mojang SPIR-V phases. |
| `wave5/` | Low fog stays visible at the nearest live bank. A newly blocked route revokes exposure eligibility without blanking the fog or moving refuges. | Isolated 0.14.8 RED confirmed Wither with a blocked route; scoped GREEN had live fog, 0 blocked exposure and 25 for the reachable control. |
| `wave6/` | Distinct visible mortar/cannon warnings; damage requires a session that received both the relevant charge and launch. An exact class seam hooks the existing mesh without replacing unrelated routines. | Isolated RED/GREEN native five-player fixtures for both families; late arrival, re-entry and no-channel paths did not inherit damage after the fix. |
| `wave7/` | Warden FRONT LIVE remains within the warning's visible lanes, even if cover disappears during wind-up. Mage warning geometry is distinct; Echo stays recognizable without a bright overlay. | Exact combined JAR passed the native FRONT wall removal check: the signed center hit, and newly exposed space had no damage or stun. |

These are isolated engine tests and shader/linkage checks, not a live client visual playtest,
a balance certification, or proof of a production deployment.

## Build and audit

Run from `releases/copimine-waves-0149/`. Supply an external, authorized runtime SDK at
`runtime/` (or mount/symlink it there locally): Java 25 in `jdk/`, pinned prior mod as
`release.jar`, exact Minecraft 26.4 `client.jar`, Fabric and game libraries, and the
resolved `compile.cp` / `runtime.cp` classpaths for this machine. Do not commit the SDK.
Wave III/IV atlas tooling uses Python 3 and Pillow. Offline preview tools additionally
use NumPy/Mesa where indicated; no dependency is added to the released mod.

```bash
bash wave12/build.sh runtime
bash wave34/build.sh
python3 wave34/combine.py runtime/release.jar wave34/out/wave34-overlay.jar wave34/out/wave34-candidate.jar
bash wave5/build.sh runtime/release.jar "$PWD/wave5/wave5-final.jar"
bash wave6/build-wave6.sh
bash wave7/build.sh --jar
mkdir -p out
python3 composer/compose-waves.py composer/plan.json out/CopiMine-0.14.9+26.4.jar --receipt out/rebuilt-entry-audit.json
sha256sum out/CopiMine-0.14.9+26.4.jar
```

The composer resolves plan paths from the current directory and rejects source
JAR mismatches, overlapping scopes, undeclared manifest edits, removed files and
wrong hashes. `composer/plan.json` is the plan for the exact tested artifacts:
do not silently repin an output with different bytes. First compare its generated
entry hashes and build flags against this audit, then rerun the native tests if
anything changed. Each layer has its own reproduction notes and tests.
