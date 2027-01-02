# R142 native quality and anti-cheat QA

All sessions used the official Minecraft 26.4 Linux client in a disposable cloud environment, exact production-equivalent GrimAC, a freshly authenticated and attested synthetic non-operator Survival player, and ordinary held item-use/left/right input. Each grade had its own fresh world and history database, and zero pre-existing tolerance. No physical PC, audible client, crafted movement packet, or event exemption was used. Exact native OpenAL null-only output and all eleven zero sound volume categories were confirmed before admission.

## Quality comparison (native producer candidate v2)

Artifact SHA-256 `1be65acfd05ce779ac7c2bb66de901e0bb47e907595fbe65c27e1b26b2a5357d`. The same fictional in-game SOS elixir was consumed at grades 20, 50 and 95. All three native item conversions preserve the exact custom item identifier, quality and count, and exactly one dose is consumed. The actual native server grant and client effect packets agree:

| Quality | Duration | Strength | Resistance | Absorption |
|---|---:|---|---|---|
| 20 | 711 ticks (35.55 seconds) | I | I | I |
| 50 | 900 ticks (45 seconds) | I | I | I |
| 95 | 1,346 ticks (67.3 seconds) | III | II | II |

All three successful cases had normal 26-tick native use, approximately 25 native/23–25 compensated held-use samples, and actual ordinary movement during and after use. Low and isolated neutral had zero in-scenario flags; high had one Timer and one TimerLimit during its software-rendered test but no NoSlow or Simulation. An initial neutral run concurrent with another software client registered a cluster of six NoSlow and six Simulation after two Timer events, before the elixir effect itself had been applied, and did not meet the movement sample gate. The fresh solo neutral repeat fully passed, with an entirely empty Grim history. No threshold or check was changed; the concurrent transient is documented rather than treated as a demonstrated quality effect regression. Normalized bytecode comparison confirms the custom item's actual use/finish/duration methods are unchanged from R141; only the item tooltip method differed in v2.

## Exact final release high-quality control

Artifact SHA-256 `6e4b5f13ec2bce695d3f610c7691a7ddeb9926711d955ab6a22d44f8fbf025d7`. This exact assembled release was retested. Quality 95 and item identity/count matched both native and compensated inventory. The signed client completed a single natural use: 25 native held ticks, 24 compensated held ticks, 22 actual moving-use ticks and 83 post-use moving ticks. The native trip lasted 1,346 ticks and the actual client received Strength amplifier 2, Resistance amplifier 1 and Absorption amplifier 1, all with duration 1,346 ticks; after another 100 native ticks their durations were 1,246. No in-scenario anti-cheat record and no kick; three startup Timer and one startup TimerLimit records. Independent decoded comparison found all 72 anti-cheat/registry entries byte-identical to the previously verified R141. No compatibility exemption or punishment relaxation added.

## Exact final release bad-dose control

A separate fresh native signed subject completed a natural 700-tick (35-second) bad ZHUZEVO dose on exactly the same release. The native and compensated inventory matched its custom item identity, count one, and quality 50. 31 native and 30 compensated held-use ticks, 28 actual moving-use ticks and 683 ordinary moving ticks after consumption; precisely one item consumed. The bad schedule emitted 12 independently timed events, first at age 18, subsequent gaps between 32 and 87 ticks (within the specified 30–90 range). All seven observed effect types were harmful; zero beneficial or neutral effects. The actual client processed 22 effect packets of those seven harmful types. Natural dose expiry removed the bad schedule.

In 138 active client-tick samples, the native visual lease kept a single ZHUZEVO mode, one stable selection seed and the same `copimine:trip_zhuzevo` post-effect resource. On natural expiry the active mode cleared, seed returned to zero, and post-effect resource returned null. These are native runtime observations of lease/profile selection, not a screenshot/per-pixel assertion. No shader compilation error was observed in the client log. The fresh Grim database had zero records during the full bad-dose/movement window; four Timer and one TimerLimit records occurred before the test window. No kick or unexpected disconnect. No changes were made to check thresholds, exemptions, or the user's PC.
