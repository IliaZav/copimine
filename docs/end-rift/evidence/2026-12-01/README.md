# Native visual evidence — 2026-12-01

Runtime under test: commit `a9f485a5` ("Double the permanent Kagune and keep four
cocoon phases"), CI run `46505359408` green, deployed EndEvent jar
`17da922bc2dfdf2c119175688fd8b45d389f59956bcacd65274d80c56c83c7b0`,
resource pack `CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip`
(SHA-1 `db32bbd7ab835b3cf90f6a12251d5ca27bdbb234`), client jar
`CopiMineClient-0.1.5+26.3.jar`
(SHA-256 `2a9207be19efb01d4117e1a6740d3bd1b4024ef03b4edfb6245d3c6ff11fe96e`).

Capture method: real Minecraft 26.3 Windows client (`javaw` HWND `57085716`),
`win shot --hwnd` from the CopiMine game-tools wrapper. Server-side state was
read with the read-only RCON reader `build/tools/rcon_exec.py`. The showroom was
created with `/cmend test showroom`, which freezes a LAST_SEAL test Guardian and
spawns the six permanent defenders without touching the official event phase.
All temporary measurement blocks (glowstone / diamond_block columns) were
removed afterwards; `execute if block … minecraft:air` returned `Test passed`.

## Committed stills

| File | What it shows | SHA-256 |
|---|---|---|
| `doubled-kagune-vs-10-block-ruler.png` | Permanent Kagune beside a 10-block `diamond_block` ruler at the same depth (camera `2053.5 72 2057.5`, yaw 180, pitch 0). The tentacle top reaches the ruler top within the READY-pose lean, i.e. ~8.3–9.7 blocks against the 4.88-block single-scale baseline. | `8e0af390ad89a0e2bec7af2de82354a2d8c0ae97b5fdc9ffa49e0cd6a3e1e48e` |
| `last-seal-six-defenders.png` | Six permanent defenders standing in a ring around the frozen Guardian, all with the doubled body. | `018221a76c4a8f1b670266dec977ec848e15db54c1e212d773d17ad6d66d78ed` |
| `cocoon-kagune-eruption.png` | `KAGUNE_ERUPTION` cast from the frozen Guardian: authored purple blade construct plus flying amethyst shards, defenders active. | `bc37a1d93a8b365b93c4304a958ae1b0a8e11db779210e22d10b1f4f0cbb951c` |
| `cocoon-ring-and-tentacles.png` | Bossbar `Страж Разлома`, Guardian with the Kagune blade fan, defender tentacles, and the `SMALL_KAGUNE` dashed ring telegraph on the floor. | `2eea148dc36ed8c8d65aa40510803552967374d5d388bd8cfe8754466ae007a8` |

## Local-only recordings (not committed; kept under `artifacts/`)

| File | What it records | SHA-256 |
|---|---|---|
| `artifacts/end-rift-native-visual/20261130-v7-doubled-kagune/cocoon-spells.webm.mkv` | 18 s of active defender windup/strike/shield-channel loop while `chest_beam` and `kagune_stab` are cast. | `8cbd1385246c86984da81b81a43a434472a9002485f3553c141d92c9f7b52afb` |
| `artifacts/end-rift-native-visual/20261130-v7-doubled-kagune/tentacle-hurt.webm.mkv` | 12 s idle baseline used for animation comparison. | `cacf438a273bf9626bf3bbaf1905a3e1226e3bdae4d13f85b3b75fa6469d67df` |

## Server-side measurements taken in the same run

```
/permanentCount=6, segmentCount=6, hitboxWidth=2.95, hitboxHeight=9.76,
 health=200.0/200.0 (2-participant profile), texture=end_rift_tentacle_hd
RIFT_TENTACLE_STATE … state=SMALL_WINDUP / SMALL_STRIKE / SHIELD_CHANNEL
RIFT_TENTACLE_ATTACK_START … slot=0..5
BOSS_CHEST_BEAM_CORE_STAGED / BOSS_CHEST_BEAM_AIM_LOCK phase=LAST_SEAL
```

## Explicit limitations (not a pass)

- The defenders still use one `Giant` carrier with a single 2.95 × 9.76 box.
  Per-bone/multipart hitboxes along the real pose (§12.2/§13.1) are **not
  implemented**; this remains an open implementation item.
- The showroom carrier is invulnerable and the damage window is closed outside an
  official fight, so the red hurt flash, the grab and the long throw could not be
  observed natively. They stay `BLOCKED` for native acceptance.
- `CocoonBeam` is an encounter-timed ability, not a `/cmend boss spell` target; it
  was not triggered in this showroom run. Three of the four active cocoon
  abilities were observed (`KAGUNE_ERUPTION`, `KAGUNE_STAB`, `SMALL_KAGUNE`);
  the beam stays `IMPLEMENTED_UNVERIFIED` natively.
- No full official fight (ritual → waves → Last Seal → victory) was played in
  this run; the event was already `RECOVERY_REQUIRED` before it started.
