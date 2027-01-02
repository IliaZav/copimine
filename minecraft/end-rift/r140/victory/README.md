# R140 victory: ash, return to rift, detonation

A replacement visual choreography, preserving the existing 20-second (400-tick) server scene and the authoritative one-time victory/reward path.

- 0–93 ticks: the four actual artist kagune meshes peel away from their distal ends, staggered by individual limb. The Guardian stays visible.
- 107–162: the actual posed body cubes crumble, darkening before their individual release.
- Ash is textured, sourced from actual posed meshes and gathers locally. It only flies toward the existing signed aperture after the body is gone (launch 176–184); all fragments arrive by 272. No proxy sphere, fake extra limb, world blocks, or debris entities.
- One authored expanding blast from tick 284 follows the last ash. It retains R139's reduced peak flash. The existing scoped server CLOSE cue moves to 284 and uses a native explosion SFX; no new soundtrack. The finish remains at 400 ticks.
- Invalid historical roof frames dissipate locally, with no arbitrarily distant aperture. Three quality levels have bounded detail. Camera tracks the ash population and retains R139's local-head culling, view preferences, no-clip checks and cleanup.

## Build and verification

With Java 25, the pinned R139 JAR, the matching Minecraft 26.4 client JAR (e.g. a read-only test copy), and Fabric dependency LAB:

    python build.py BASE_JAR TARGET_JAR CLIENT_JAR FABRIC_LAB JDK_HOME
    python test_render.py TARGET_JAR CLIENT_JAR FABRIC_LAB JDK_HOME

Only a new output JAR under this source workspace may be written. The builder checks exact base and client dependency hashes, preserves all other entries, verifies ZIP integrity, and does not touch any running service, installed game or user settings.

The headless render harness runs the actual body geometry callback, victory mesh render entry, dust paths and camera math with CPU captures (no Minecraft window, audio device, OpenGL or GPU). The diagnostic contact sheet is a geometry-only visualization, not an actual shaderpack screenshot. Native scene lifecycle evidence uses a disposable loopback test server and synthetic clients; the private signed test fixture isn't included in these public sources.
