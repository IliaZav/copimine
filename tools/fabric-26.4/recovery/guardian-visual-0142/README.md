# CopiMine Guardian visual release · Fabric 0.14.2

This reproducible source overlay for Minecraft 26.4, Fabric Loader 0.20.1
and JDK 25 requires exact 0.14.1+26.4:
`27e871c6f9a7a658b1cee8466f97e11ddb252eb7261e1749058651d23d5761e2`.
The original [client ZIP](https://copimine.ru/assets/downloads/copimine-fabric-0.14.1-mc26.4-27e871c6f9a7.zip)
contains this JAR under `mods/CopiMine-0.14.1+26.4.jar`. The output is
0.14.2+26.4, SHA-256
`37c3eb37148a3ab8f38235df56d4cf09f01bb3a31f9c23be2c186e5091209140`.

* IV arena: signed decoration points produce six variants of shallow stone
  masonry and visibly translucent broken arches. Sections are decoration,
  not new cover or terrain collision. Light at the falling fragments
  follows existing signed trajectories. Old visibility and depth tests
  remain, and the same slit closes in the final scene. The 272/400 tick
  timelines, movement and actual terrain edits do not change.
* IV tentacles: six connected tapered sections with a new original
  muted 64×64 material. Only IV's roles 20–23 and one cinematic rail call
  are affected; reach, lock, role-21 hitbox, other mobs and cast timing
  stay intact. The six cinematic rails are 28% thicker without moving
  anchors, controls or endpoints. No extra world geometry is damaging.
* Guardian HUD: I–III use individual colors/marks with one readable HP
  scale; IV has its own layout. A backwards-compatible capability adds
  authoritative HP, max HP, form and actual vulnerability for active
  participants only. The optional signed decorative supports are not a
  fabricated shield. Hide on spectator/zero-health/stale snapshots; do not
  touch Wave VII, older clients, vanilla boss rows or player permissions.

```bash
python3 build-reviewed.py --base "$BASE_JAR" --runtime "$RUNTIME" --output "$OUT_DIR/CopiMine-0.14.2+26.4.jar"
COPIMINE_RUNTIME_DIR="$RUNTIME" bash tests/native/run-native.sh "$OUT_DIR/CopiMine-0.14.2+26.4.jar"
EXPECTED_SHA256=37c3eb37148a3ab8f38235df56d4cf09f01bb3a31f9c23be2c186e5091209140 \
  bash tests/client/run-capture.sh "$CAPTURE_RUNTIME" "$OUT_DIR/CopiMine-0.14.2+26.4.jar" "$RUNTIME"
python3 tests/client/verify-gpu.py /path/to/disposable/capture/screenshots
```

The pinned game cache comes from `../guardian-0137/prepare-runtime.sh`.
The CUDA-free capture runs a genuine Minecraft Fabric client with
SDL/Mesa, test data and a disposable world. No command in this source
package deploys or requests access to player accounts or storage.
