# Phase IV readability, R139

This is a client-only presentation change against the gated R138 release. No changes to arena blocks, server checks, hit geometry, timing, phase routing, artist animations, or audio.

* Active combat is clear of persistent floor sigils, crossed lines, golden enrage spikes, and perimeter emitters. Actual targets retain a thin tether and a small anchor marker during a server-confirmed grab.
* Cross/implosion warnings keep their exact footprint, borders and timing; the translucent fill no longer blankets the floor.
* The victory vortex keeps its phase, accretion disk, traveling ring and fragments, but its peak white billboard is smaller, dimmer and less dense.
* On camera return, first-person uses the vanilla local-head culling inside 1.25 blocks; shots farther away retain the third-person model. A user already in third person stays in third person. The view and game camera settings are not moved or overwritten by this change.

## Build and verification

With Java 25, Minecraft client 26.4 / Fabric dependencies, Python 3, and the pinned R138 artifact, run:

    python build.py BASE_JAR TARGET_JAR CLIENT_ROOT FABRIC_LAB JDK_HOME
    python test_render.py BASE_JAR TARGET_JAR CLIENT_ROOT FABRIC_LAB JDK_HOME
    python test_camera.py BASE_JAR TARGET_JAR CLIENT_ROOT FABRIC_LAB JDK_HOME

The build checks R138 SHA-256, verifies exact ZIP changes, preserves every other entry and refuses to replace an existing target. For a merged artifact, pass it in place of TARGET_JAR to the two test commands.

The render test uses actual compiled emitters with a capturing sink and offscreen Java2D views, no Minecraft window, audio device or OpenGL. The camera test executes the exact injection callback with a deterministic test-only replacement for the world-dependent shot provider. It does not measure a specific shaderpack, GPU frame time or a live multiplayer camera. Static ceiling/wall lights are existing blocks; the arena and cinematic choreography are not rebuilt.
