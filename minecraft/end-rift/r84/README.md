# CopiMine R84 — OverloadSceneRenderer StackMapTable Fix

Minimal 1-class overlay on top of verified `CopiMine-R83.jar` (`2d4c66f567ac82c65e2cd039c9b371bf0fbc2c603d438961854636d7ddb6de6a`).

## Root Cause & Fix
- `r78/AnimaticsPatch.java` patched `me/copimine/client/OverloadSceneRenderer.lambda$register$0` using `ClassWriter.COMPUTE_MAXS` with an explicit `F_SAME` frame after `dstore 10` (dropping `locals[10] = double` before branch target `@212`), causing a real JVM `VerifyError` at client init (`RiftClient.onInitializeClient`).
- `FixOverloadFrames.java` re-emits `OverloadSceneRenderer.class` with `ClassWriter.COMPUTE_FRAMES` (classpath-aware `getCommonSuperClass`), verified by `BasicVerifier + SimpleVerifier`.
- `FrameAudit.java` checks raw JVM §4.10.1.4 `StackMapTable` transitions across all `me/copimine/**` classes:
  - Before (`R83`): `classes=2298 methods=20667 errors=2` (both in `OverloadSceneRenderer.lambda$register$0`).
  - After (`R84`): `classes=2298 methods=20667 errors=0`.

## Artifact & Production
- Version: `0.15.2-rift-r84`
- SHA-256: `b995157418f90335eddd3ae0b026fb3b09835f5632680cdc62697768d567e36a`
- Launcher Release ID: `2775a029dfcf42dc` (Deploy ID `2dc45f94f8de48ce`)
- Overlay: `1` class (`me/copimine/client/OverloadSceneRenderer.class`); all `3230` other entries and `25/25` `R76` civic classes are byte-for-byte identical to `R83`.
- Backups: `/opt/copimine-backups/rift-r84-b995157418f9`, `/opt/copimine-backups/mod-deploys/mod-20261227-185026-2dc45f94f8de48ce`.
- Live checks: `game/status` `26.4` online/ready/linkReady/gameSkinSync, `elections` `civic_v2 single_treasury`, direct download HTTP `200` SHA-256 match, `.torrent` HTTP `200`, `/api/v6/admin/narcotics` HTTP `401`, `launcher=2.0.7`.
