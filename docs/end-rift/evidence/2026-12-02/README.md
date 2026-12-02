# Native visual evidence — 2026-12-02

Runtime under test: the `74b45aef` release line plus the CodeRabbit follow-up on
`43c670c5` (forge journal allow-list, installed-phase burns, restore retry, real
carved-cell burn test, sky-hail log, lake clamp, and the two probe fixes).

This file is filled only from a real Minecraft 26.3 Windows client. F2 stills are
written by the game itself; `build/tools/native_shot.ps1` copies them here under
meaningful names. Server state is read through RCON on the game host
(`build/tools/native_rcon.sh`).

## Environment

| Item | Value |
|---|---|
| Client | `javaw`, window `Minecraft* 26.3`, instance `ElyPrismLauncher/Copimine` |
| Client log | `C:\Users\zavod\AppData\Roaming\ElyPrismLauncher\instances\Copimine\minecraft\logs\latest.log` |
| Server | `copimine-game.service`, `environment: local`, RCON only over SSH |
| Capture helper | `build/tools/native_shot.ps1` (F2 → `artifacts/end-rift-native-visual/20261202-native-acceptance/`) |

## Stills

| File | What it shows | SHA-256 |
|---|---|---|
| (pending) | — | — |

## Server-side observations

```
(pending)
```

## Blockers

Anything not observed in a real client stays `BLOCKED`/`NATIVE_BLOCKED` in
`V7_TRACEABILITY_MATRIX.md`; this file never upgrades a row without a still or a
recorded client observation.
