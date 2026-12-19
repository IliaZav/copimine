# CopiMine Platform Audit 0.14.0 for Minecraft 26.4 / Fabric

This add-on is a reproducible, narrow update to the exact public 0.13.9
CopiMine mod. It is not a reconstruction of every original module from the
historical release branches. Compile against the unchanged runtime libraries;
do not replace unrelated classes or use one of the older Paper plugins.

- Laboratory: strict server-side brewing deadline, unambiguous supported
  ingredient keys, no custom artifact accepted by its vanilla backing item,
  safely splits selected stacks, transactional final rune on full inventory.
  The client invalidates stale slot selections and draws the authoritative
  countdown. Alchemy secrets/production formulas are not part of this source.
- Elections: durable candidate names for eligible offline decisions and
  rejection, without a post-decision online lookup.
- Worlds/admin: accurate status/return value for durable world changes,
  including one failure and no optimistic success when persistence refuses.
- Bank terminal and election lectern use original opaque 16×16 pixel art.
  The resource pack retains the same block identifiers and geometry.
- Economy, custom artifact IDs, world formats, event timing/damage/areas,
  compatibility rules and voice-chat dependencies are unchanged.

Run from this directory. The pinned runtime can be prepared with
`../guardian-0137/prepare-runtime.sh /absolute/path/runtime`. Download and
extract only `mods/CopiMine-0.13.9+26.4.jar` from the official previous version
[client archive](https://copimine.ru/assets/downloads/copimine-fabric-0.13.9-mc26.4-468d4d34e4d1.zip).
If copying from a trusted local release, use the same SHA-256:

```text
0.13.9+26.4  468d4d34e4d1c651ac5736b96fac2b61ad771852c3d786582d0da8880cb4c6ac
0.14.0+26.4  19dc9fe5c63f075a78a70fba223f70f689d90acfec3362009b0bad2adb1b5f50
```

```bash
bash build-reviewed.sh "$RUNTIME" "$BASE_JAR" "$NEW_JAR"
bash tests/alchemy/contracts/run-contracts.sh "$BASE_JAR" "$NEW_JAR" "$RUNTIME"
COPIMINE_RUNTIME_DIR="$RUNTIME" bash tests/alchemy/native/run-native.sh "$NEW_JAR"
export EXPECTED_SHA256=19dc9fe5c63f075a78a70fba223f70f689d90acfec3362009b0bad2adb1b5f50
bash tests/worlds/admin/run.sh "$RUNTIME" "$NEW_JAR"
bash tests/worlds/election/run.sh "$RUNTIME" "$NEW_JAR"
python3 verify_block_art.py "$BASE_JAR" "$RUNTIME/client.jar"
```

Harnesses run in isolated disposable directories. The local test-only alchemy
seed does not define or modify any actual server recipes. The two art scripts
require Pillow; `make_block_art.py` reproduces the six committed PNGs and
two models, and `render_preview.py` makes an isometric still. Production and
real client visuals should be verified separately from server fixtures.
