# R142 — fictional Жужево world distortion

Exact R141 transport base. This client-only overlay changes only the dedicated fictional ZHUZEVO visual branch. It does not change item recipes, gameplay statuses, duration, anti-cheat, server, hitboxes, interaction reach, camera, audio, HUD, or any of the other fifteen effect profiles.

Each uninterrupted ZHUZEVO dose gets one of twenty distinct shader presets chosen by a stable seed from the existing local UUID and dose-start timestamp. The shader never rotates the main preset during the dose. Two separate seeded temporary anomaly streams may activate or be skipped at independent times. The streams have smooth beginnings/endings and seven bounded color/optical effects without false UI, screen messages or exposure flashes. The world center is kept comparatively legible, with a mostly stationary luminance baseline for low-detail surfaces. The existing screen-effect intensity slider and grade envelope scale the entire pass; absent dose, zero grade envelope or zero slider are exactly pixel-neutral. Other modes never select this shader.

The twenty main presets cover hollow corridor, phantom twin, broken reflection, charcoal relief, violet mercury, dissonant ribbons, ink bloom, bleached monochrome, optical rings, shadow echoes, angular kaleidoscope, crumbling mosaic, narrowing passage, tilted sea, amber corrosion, spectral misregistration, drifting vapor, crushing corners, falling projection and black-water ripples. The names are source documentation only; no text is rendered onto the game screen.

Same UUID/mode and unexpired packet refresh retains original dose start and grade. Expired, explicit end, other player, disconnect or different mode gets no seed. The new lease helper plugs into the already-existing `TripVisuals.accept` constructor site and uses only the previously reserved fourth float of the existing post-processing UBO. The normal packet identifier, codec and network protocol remain unchanged. Other modes retain their prior lease semantics and continue ignoring this reserved float.

## Rebuild and verify

With matching 26.4 Java 25 dependencies, the exact R141 JAR, Fabric lab and JDK:

    python build.py BASE_JAR TARGET_JAR LAB_DIR JDK_HOME
    python run_checks.py TARGET_JAR LAB_DIR JDK_HOME
    MESA_SHADER_CACHE_DISABLE=true LIBGL_ALWAYS_SOFTWARE=true EGL_PLATFORM=surfaceless python shader_test.py TARGET_JAR [contact.jpg]

The builder pins the artifact and client API hashes, updates three existing entries, adds two new, and verifies all unaffected ZIP bytes. The native Java tests exercise client wire/lease lifecycle, real collision voxel shapes and existing camera bindings, and the shader harness compiles the JAR's actual GLSL on software OpenGL EGL headlessly. Its contact sheet is a synthetic fixture; numeric temporal measurements are bounded controlled samples, not a medical photosensitivity guarantee or hardware driver/live multiplayer acceptance. Test sheet labels are outside the in-game shader and appear only in diagnostics.
