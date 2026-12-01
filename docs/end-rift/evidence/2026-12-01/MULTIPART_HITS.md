# Native multipart hit evidence — 2026-12-01

Runtime under test: EndEvent jar
`44230444a5fcb8b608d02e01fbe15a5619577e48eca54be480b99e975c136d9e`
(2 739 418 B), deployed to `/opt/copimine-game/minecraft/server/plugins/`
(`sha256sum` matched on the server), `copimine-game.service` active. Client:
the real Minecraft 26.3 `javaw` window, HWND `60492010`.

Server-side state was read with the read-only RCON reader
`build/tools/rcon_exec.py`; the client was driven with `win shot --hwnd` and
`win drive --proc javaw` from the CopiMine game-tools wrapper.

## Setup

`/cmend test showroom` spawned the LAST_SEAL test Guardian and the six
permanent defenders. `RIFT_TENTACLE_REGIONS … sections=4 carriers=12` was
logged for every defender, and `data get entity … Pos` found all twelve
carriers. Slot 2 at `2053.5 72 2051.5` was used for every swing:

| Region | Middle-column carrier | Feet Y | Section centre Y |
|---|---|---|---|
| 0 | `bf615f6b-081a-4031-b214-0995043a979d` | 71.6696 | 73.22 |
| 1 | `c740c1f0-df7d-46f6-8041-845eaec0f6e3` (body) | 74.1096 | 75.66 |
| 2 | `8f81e475-6830-4ad9-9d3e-079d184e85e6` | 76.5496 | 78.10 |
| 3 | `681cf2fa-f22a-4c5a-8fe0-803a264a140b` | 78.9896 | 80.54 |

The camera was never rotated: the player was teleported to
`2052.5 <top> 2050.5` (the server snaps a teleport to the block centre) and the
existing view (`yaw -42.433735`, `pitch -1.2049097`) already crosses all four
sections with a perpendicular offset of 0.07–0.29 blocks. Only the standing
height changed, through temporary `glowstone` blocks at `2052 73/75/78 2050`.

## Result

| Eye Y | Section under the crosshair | Logged route |
|---|---|---|
| 73.62 (arena floor) | base | `region=0`, hitbox `b1e231ce…` |
| 75.62 (block at y=73) | middle | `region=1`, hitbox `c740c1f0…` |
| 77.62 (block at y=75) | upper | `region=2`, hitbox `8f81e475…` |
| 80.62 (block at y=78) | tip | `region=3`, hitbox `681cf2fa…` |

Each click produced the full native chain:
`RIFT_TENTACLE_DAMAGE_ATTEMPT` (`cancelled_before=false attacker_active=true
window_open=true animation_damage_open=true`), `RIFT_TENTACLE_DAMAGE`
(`damage=1.000`, HP 200 → 196 over the four swings), and
`RIFT_TENTACLE_DAMAGE_ROUTE` with the region above. No hit was routed to a
region other than the one the crosshair was on.

| File | What it shows | SHA-256 |
|---|---|---|
| `multipart-section-0.png` | crosshair on the base section, `Страж Разлома` nameplate | `0803059e4514d885478aea1c8526d11530567c0dedf6300a50e192d8d0fa0bb8` |
| `multipart-section-1.png` | crosshair on the middle section | `699c2bdb654620be5c79671b54eb1fe21f8cf3eb4e8b7bd60ceacf75cb741a62` |
| `multipart-section-2.png` | crosshair on the upper section | `04616ff9bbb6733c7abe7adea455e5c30b7bf0fe72959ceedf4615e02d41cb3a` |
| `multipart-section-3.png` | crosshair on the tip section | `bcfef38e2e11fd322c50005098a493d45943bc811b8e2cfcc54be30bffaf3ac1` |

## Regression found and fixed by this run

The permanent mother carrier was anchored at section 1 but still used the
whole-rig scale: `attribute d7b93c51… minecraft:scale get` returned
`0.8358333`, so a ~10-block box stood with its feet on the section anchor.
Swings at eye 75.62 and 77.62 both hit that box first and routed to
`region=1`. The carrier now uses `bodyCarrierScale`
(`0.25839999318122864` on the fixed jar), and the table above shows each
section being reached on its own.

## Cleanup

All temporary `glowstone` blocks were replaced with `minecraft:air` and
verified with `execute if block … minecraft:air` (`Test passed`). The
`knockback_resistance` attribute and the `resistance` effect were reset,
`/cmend reset confirm` cleared the showroom progress and left the event in
`COLLECTING`.

## Limits

- One defender (slot 2) and one animation state were exercised. Slots 3–5 and
  the leaning poses have the same geometry by construction but were not swung
  at natively.
- The simultaneous two-carrier overlap that `RIFT_TENTACLE_DAMAGE_DEDUP`
  covers was not produced natively; it stays covered by the unit probe only.
- The red hurt flash was not captured: the showroom carrier is not a legal
  official target, so vanilla hurt feedback is suppressed.
