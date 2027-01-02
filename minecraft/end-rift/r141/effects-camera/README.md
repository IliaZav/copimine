# CopiMine R141: fantasy visual effects and apparent eye height

Client-only update against exact R140 transport. No changes to narcotic/elixir server mechanics, duration, recipes, player hitboxes, interaction reach, movement, anti-cheat, sound, or installed game.

All 16 existing post-effect profiles (covering the twelve fictional elixirs and roulette modes) use one dynamic world shader. Feta: dimensional tunnel; Kola: rising glass lenses; Girion: jade liquid; SBP: dreamy amber/lilac clarity; SOS: heavy copper curvature; Drun: prism mirror; Chups: chunky posterized pixels; Borshevik: green double exposure; Ashveil: ember heat; Soulfire: teal spectral outlines; Voidtear: mirrored peripheral fragments; Zhuzevo: carousel plus four distinct roulette color profiles. Grade-dependent strength, elapsed time, fade-in/out and the existing Screen Effects slider control all profiles. Zero effect/slider produces the original pixels. The center remains comparatively stable, and the world pass never touches the HUD. There are no stroboscopic flash effects.

The avatar's original scale was visually applied to its rendered mesh only. The new camera adjusts the already-interpolated native eye using that same local actor's actual visual scale; its third-person distance passes through Minecraft's own collision zoom. Height offsets use native voxel shapes, loaded neighboring chunks and a swept near-plane clearance. Growth/shrink/taper/safe fallback are smooth; on actual native pose or physical size changes the new eye remains within its bounds. No camera modification is applied to camera targets other than the alive local participant, mounts, sleeping, panoramic or cinematic views. Reduced/zero screen-effects sets reduced/zero camera adjustment. Server interactions continue from the genuine native player eye and hitbox (visual presentation only).

## Rebuild and verify

With Java 25, the exact base R140 transport artifact and the Fabric lab directory containing the matching official 26.4 client-api.jar, libraries and API:

    python build.py BASE_JAR TARGET_JAR LAB_DIR JDK_HOME
    python run_checks.py TARGET_JAR LAB_DIR JDK_HOME
    MESA_SHADER_CACHE_DISABLE=true LIBGL_ALWAYS_SOFTWARE=true EGL_PLATFORM=surfaceless python shader_runtime_test.py TARGET_JAR [contact.jpg]

The output JAR must be a new file under this source workspace. The builder pins base/game artifact SHA-256, preserves every other ZIP entry, and verifies exact changed entries. The tests execute actual Minecraft eye binding bytecode checks, the official native CollisionGetter voxel shape implementation, the release's TripVisuals codec/lease API and the exact GLSL plus all JSON uniforms on headless EGL/Mesa llvmpipe. No server, Minecraft client, display window or sound engine is started. The visual proof is a synthetic arena contact sheet, not a shaderpack screenshot or live multiplayer test. Temporal metrics are controlled test samples, not a medical photosensitivity guarantee.

Rebase audit: all 23 entries in the prior tested effects delta are byte-identical in the new build; all 3,996 unaffected R140 transport entries remain byte-identical. The existing camera cinematics and all 13 R140 victory classes remain untouched, and the 155,781-assertion victory renderer/camera test passes on this exact rebase. No R140 delta overlaps the 23 new/changed effect entries. The only edited shared configuration appends `TripScaleCameraMixin` to the existing client list.
