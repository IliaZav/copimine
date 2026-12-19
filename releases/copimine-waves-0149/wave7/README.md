# Wave VII scoped Fabric 26.4 patch

This overlay was built against exact CopiMine release JAR 0.14.8+26.4 SHA
`8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df`.
It doesn't claim that the pinned source tree itself compiles to the released JAR.

- The Warden's 12-across ×10-forward FRONT used physically clipped warning
  stripes but checked damage against a full rectangle independently. Removing
  a blocking wall during the 30-tick charge could enable damage/stun in an area
  never signed for that player. The existing authentic warnings remain the
  upper bound at release. Newly blocked spans shorten instead; native LOS,
  separate floor support, existing cooldowns and damage/stun magnitudes remain.
- The client uses very small exposed boundaries and end marks to show the
  signed footprint, not an imaginary larger mat across solid cover. Mage
  Ring and Crown show distinct chalk and raised bone cues only while charging,
  over the actual signed tooth placements. The stock active Evoker Fangs
  still provide the release visuals. Same 950/1600-quad top-level caps, assets
  and untouched non-Wave-VII meshes.
- Echo retains the user's actual owner-specific skin, model, layers and scoped
  hit/state/projectile logic. It is paler and more transparent with no extra
  fullbright eyes overlay; no player-name/bossbar, AI or hitbox change.
- Footfall, Marksmen, Giant, Guardian and other waves are not patched.

`./build.sh --jar`: Java 25 compile plus deterministic add-only composition.
Use the seven classes in `output` and the two side-specific mixin descriptors
in a combined 0.14.9 release. The standalone Wave VII witness JAR preserves
baseline version metadata and all original bytes except the Fabric mixin list.
Do not publish it in place of the team's combined artifact.

`./contracts.sh`: stock real Warden rectangle is a RED predicate witness
while helper/actual mesh record calculations GREEN. `./knot-check.sh`: separate
headless Fabric Knot class-transform verification of SERVER and CLIENT (no GPU
or in-game view). `./native/run.sh <jar> <sha> front-cover|duo|five|footfall`:
disposable Minecraft fixtures with actual entities, server ticks, and optional
client-wire loops. `front-cover` sets up a real obsidian wall for the warning,
removes it while still winding up, and asserts center hit but neither expanded
LIVE trace nor harm/lock on the now-exposed outside player.
