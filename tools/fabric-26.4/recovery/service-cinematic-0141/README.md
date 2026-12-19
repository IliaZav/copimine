# CopiMine 0.14.1 — native Fabric menus and Guardian IV

This source-only overlay is additive to the exact 0.14.0 Fabric mod. It
does not reconstruct the complete historical source tree or change stored data
formats. Use Minecraft 26.4, Fabric Loader 0.20.1, and JDK 25.

| Artifact | SHA-256 |
| --- | --- |
| Source baseline mod 0.14.0+26.4 | `19dc9fe5c63f075a78a70fba223f70f689d90acfec3362009b0bad2adb1b5f50` |
| Result mod 0.14.1+26.4 | `27e871c6f9a7a658b1cee8466f97e11ddb252eb7261e1749058651d23d5761e2` |

The previous official [client ZIP](https://copimine.ru/assets/downloads/copimine-fabric-0.14.0-mc26.4-19dc9fe5c63f.zip)
contains the baseline under `mods/CopiMine-0.14.0+26.4.jar`. Prepare a
pinned local runtime using `../guardian-0137/prepare-runtime.sh`.

- The new native terminal separates balance, deposits/withdrawals, transfers,
  and history with real confirmations and receipts. The shop has search,
  categories, native item detail and separate pickup, with additive fabric
  catalog capability and working legacy fallback. AR purchases remain the
  website's responsibility. The new confirmed product link uses only a
  strict catalog ID and the existing CopiMine origin; it never charges AR.
- The other four screen families use the same muted tooling palette:
  alchemy's four readable seals, worlds with actual door/radius status,
  dungeon builder with honest state and disabled reasons, and the five
  server administration tabs. Existing command authorization is unchanged;
  the new admin confirmation layer never changes the server protocol.
- Guardian IV uses a depth-tested narrow light seam, real flagged debris
  anchors, grounded silhouettes, and the same seam to close after victory.
  The external authoring floor and its assets, Guardian attacks, collision,
  arena timelines (272 / 400 ticks) and rules are unchanged.

```bash
python3 build-reviewed.py --base "$BASE_JAR" --runtime "$RUNTIME" --output "$OUT_DIR/CopiMine-0.14.1+26.4.jar"
export EXPECTED_SHA256=27e871c6f9a7a658b1cee8466f97e11ddb252eb7261e1749058651d23d5761e2
bash tests/test-contracts.sh "$RUNTIME" "$OUT_DIR/CopiMine-0.14.1+26.4.jar"
COPIMINE_RUNTIME_DIR="$RUNTIME" bash ../guardian-0137/native/run-native.sh "$OUT_DIR/CopiMine-0.14.1+26.4.jar" forms
```

The catalog fixture starts a new loopback-only PostgreSQL 17 instance and a
disposable Fabric dedicated server, with artificial players and test-only
operations. `tests/service-native/run-native-server.sh` takes the runtime,
mod JAR, unpacked Debian PostgreSQL runtime root, repo migration folder and
the bundled PostgreSQL JDBC JAR. Extract the driver from the exact game
bundle path `META-INF/copimine-libs/postgresql.jar`. Never use a real
database or transfer existing credentials.

The optional `matrix/run-matrix.sh` expects the existing pinned Minecraft
capture cache (official JDK/client/Mojang resources and a generated runtime
classpath), the exact signed-off artifact and the runtime root. It opens
an isolated game instance, loads only synthetic content and emits 30 gaming
screenshots across the five screen types. Scene appearance, voice chat and
production checks should distinguish an actual live playthrough from those
isolated fixture events.
