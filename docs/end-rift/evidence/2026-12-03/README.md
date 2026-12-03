# Native evidence — 2026-12-03 (post-fix jar `f16ba458`)

This file records a controlled native Minecraft 26.3 run against the release
candidate that replaced `d1be213b`. The only code change between `b18e974d`
(N-03/N-05 fix, already live-verified on `d1be213b`) and this jar is the JOML
build fix in `PermanentKaguneRig` plus the owner merge `322b33ff` content that
was already in the tree; the candidate was rebuilt reproducibly and re-pinned as
`f16ba458…`.

| Item | Value |
|---|---|
| Source | `e6c54783` on `deepseek/end-rift-v7-full-rework` |
| CI | run `46992778826`: `static-and-contract` success, `migration-postgres-contract` success, `java-plugins` success |
| Server jar | `f16ba4589b4bb32df667d6940203ab428d06afe17e958656aa0d7ca9ac6d25bf`, 3 170 852 B |
| Backup | `/opt/copimine-game/backups/end-rift-jar-20261203T001716Z` |
| Deploy | staged and installed hash equal, `Done (46.610s)`, new boot 09:13:04 |
| Post-boot errors | 0 `SEVERE`/`ERROR` after the `Done (` line |
| Client | Prism instance `Copimine`, `CopiMineClient-0.1.5+26.3.jar` SHA-512 `9092c1f6…f2ac5`, 30 909 672 B |
| Resource pack | server-pushed `CopiMineResourcePack-26.3-cb14d7867b5b6c6f.zip`, candidate SHA-256 `cb14d786…ff13e`, 34 299 432 B |
| AuthMe | production `settings.restrictions.dialog.preJoin.enable: true` restored from `config.yml.bak-acceptance-20261203` before the restart |
| Stills | `artifacts/end-rift-native-visual/20261203-postfix-acceptance/` (untracked; hashes below) |

The tester joined with the temporarily disabled AuthMe pre-join dialog (the
N-01 client limitation, unchanged), ran the RCON checks, then restored the dialog
and restarted the host. A normal join through this Fabric client is still kicked
after ~30 s while `preJoin.enable: true`; the owner decision on that is open.

## What was run and observed

1. `cmend test wave 6 capture` — refused before any spawn:

   ```
   Волна 6 — осада Тарана Разлома: ритуальной сферы и захвата в ней нет;
   используйте /cmend test wave 6 combat.
   ```

   This is the N-03 fix answering on the deployed jar; `cmend status` afterwards
   stayed `wave=0 event-mobs=0 boss=none` (no rollback side effects).

2. `cmend test wave 6 combat` (tester in survival inside the arena) — siege
   sandbox created, real Rift Ram alive (`Таран Разлома`, health 191.58), tower
   raised at stages 0/1 through `cmend test ram <stage>`; HUD read
   `Таран Разлома — опора треснула 0/3` and
   `Таран Разлома — плит осталось: …`. The forge/trench batches and the
   `END_RIFT_RAM_PILLAR_COLLIDER_CLEARED … restored=` journal lines were logged.
   The armored ram body could not be framed legibly in this run; the row stays
   `NATIVE_BLOCKED` exactly as in the 2026-12-02 evidence (N-06).

3. `cmend test wave 1` — 25 wave mobs, `cmend test visuals mobs` answered with
   exactly 12 `MOB_VISUAL uuid=` lines plus the summary, and the server log kept
   all 25 detail lines:

   ```
   MOB_VISUAL_TOTAL=25 distinctVisuals=2 roles={WAVE_MOB=24, ELITE=1}
   senderLines=12 fullDetail=server-log official_phase_unchanged=true
   roster_unchanged=true victory_unchanged=true
   ```

   This is the N-05 fix (reply packet stays under the RCON limit; full detail in
   `latest.log`: 25 `MOB_VISUAL uuid=` lines plus the same total line).

4. Guardian phases on `f16ba458`: `cmend boss spawn` → `6000/6000`;
   `cmend boss phase rift` (HP drop), `overload`, `last_seal` →
   `hp=1740/6000 physical=1740/6000`, `bossPhase=LAST_SEAL`. `cmend boss spell
   chest_beam` started, `cmend debug boss --json` reported animation
   `CHEST_STRIKE`, 11 hitbox proxies, 6 permanent tentacles bound to the viewer.
   The boss bar and phase/HP transitions were observed; the Guardian body was
   not framed legibly in this run (same limitation as 2026-12-02), so the
   close-up visual row is not upgraded.

5. `cmend test showroom` — the static boss, its tentacles and the wave-mob
   lineup were spawned; two Kagune tentacles and the boss bar rendered; the
   roster was then removed with `cmend cleanup confirm`.

6. Restart resilience — the host was restarted with the production AuthMe file
   restored. New boot: `[09:13:04] Done (44.787s)!`, `ERR_AFTER_BOOT=0`,
   `state=COLLECTING generation=47 wave=0 event-mobs=0 boss=none`,
   `END_RIFT_INVARIANTS failures=0`, `journal=RESTORED entries=176`,
   `ownedLiving=0 temporaryDisplays=5`, `audience=0`. No duplicate structures or
   recovery-required flag.

7. Post-run cleanup — `cmend cleanup confirm`, `cmend wave clear`,
   `cmend reset confirm` → `wave=0 event-mobs=0 boss=none`, `occupied=0`,
   `gate=RESTORED`; `bossPhase=LAST_SEAL` remains the known cosmetic residue of
   the showroom (reset to `AWAKENING` on the next real spawn).

## Stills

| File | What it shows | SHA-256 |
|---|---|---|
| `20261203-wave6-ram-tower-stage0.png` | Wave 6 siege HUD `опора треснула 0/3`, tower stage 0 built | `9fcc4a29b30a4e28439fd280bcbe4824635dc510a47fad0afc5528f352c45fc1` |
| `20261203-wave6-ram-plates-overview.png` | Rift Ram/tower area, red pillars and crack decals | `305eea616efdcb124da5b1d14eb333d06d61e2ed895f1c5af1463eefa00d1e5e` |
| `20261203-showroom-lineup.png` | Showroom with the static boss bar visible | `d01d19cb5ebf5ad4cfdd2683d4829d5b0d86b78054c86ca63b81ed6f78f1aff4` |
| `20261203-showroom-boss-close.png` | Two permanent Kagune tentacles rising in the arena | `b857b3bd7cd62a99b154bf29d08ffb890d45489156ec93653aebc7935757580b` |
| `20261203-boss-last-seal.png` | `Страж Разлома` bar at `1 740 / 6 000`, LAST_SEAL | `4e07ef77137359dc83e9ae0ff24b9e5960ab8012a62e50f1dcfaf908d81337e1` |
| `20261203-boss-chest-beam.png` | Chest-beam cast started, boss bar still LAST_SEAL | `155df6cf22008da8d0d94753bb3081df9eb703088431714a6618a04c9e08a674` |
| `20261203-f3-debug.png` | F3: position `2079.2 / 2016.6 / 100`, client 26.3, server brand Paper | `50d73380d96f12759f826c1b87c66ef17c780644dfb93fba2dcfa40eed205078` |

The exploratory probe frames (`*-entity-probe*.png`, `*-render-probe*.png`)
were diagnostics for entity framing and are deliberately not listed as feature
evidence. No frame in this run is used to claim the Guardian body, the ram armor
or a shader/custom-model render that was not actually legible.

## Still not observed (unchanged)

- Death and disconnect in the middle of a live wave, and duo Q/W/E abilities:
  `NATIVE_BLOCKED` (one authenticated client).
- Armored Wave 6 ram close-up: `NATIVE_BLOCKED` visual gap (textures present).
- Permanent Kagune rig survival across a restart: `NATIVE_BLOCKED` in this run —
  the boss was cleared before the host restart, so there was no live rig to
  recover. The small-Kagune roster was superseded by the owner's permanent rig
  in `322b33ff`; its restoration classes are unreferenced (see ledger).
- Wave 7 V4 author assets: `BLOCKED-ASSET`.
- Signed native receipt: impossible without `MIGRATION_ACCEPTANCE_PUBLIC_KEY`;
  `nativeVerified` stays `false`.
