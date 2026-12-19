# Wave 5 · Black Tide (0.14.9 scoped candidate)

Exact input: Minecraft 26.4 / Fabric, CopiMine 0.14.8 JAR `8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df`.
Exact output: `wave5-final.jar` SHA-256 `cea4e3607439027755dba2c5601e3905f8ec1bafc773270958825a3f01109904`.

## Why

* Previously, the player nearest a live bank could have a blank area around their feet: the mesh discarded the entire closest wake even when that bank was live and could affect the player's collision box. The low layer now stays visible without covering the camera.
* Absolute Minecraft time was converted to 32-bit floating-point before computing render age. Even under a valid lease, it could jump or stall after sufficient world ticks. The renderer now subtracts two long ticks before applying the fractional frame step.
* EARLY WARN established a route to a shelter. A newly placed obstacle could later cut that route without changing any signed shelter seats; the exposure gate trusted the earlier proof. LIVE now also checks the actual route before granting exposure eligibility. A disconnected route loses that receipt and its personal exposure flag for this LIVE window, not the physical fog view. The fog does not move safe seats or grant immunity merely from standing in an unrelated portion of the arena. Wards, support, body/floor tests, arrivals, and active ticks remain authoritative.

## Visual direction

Low, soft-edged layers follow the exact signed floor. A brief early wake and low brass/verdigris shelter trim give the warning a silhouette; LIVE builds distressed bands outside the clear refuge. Other floors and walls remain separate, clearance and footprint are hard bounds, and no new shader, network IDs, textures, or elite models are introduced. Renderer ceilings: 1,800/1,100 faces at normal/reduced effects.

## Verification

* `build.sh ../runtime/release.jar "$PWD/wave5-final.jar"` compiles against exact Minecraft/Fabric APIs, checks original RED/new GREEN for the geometry, and emits member-level proof in `build/manifest.json`. Original event driver source at pinned `9f6db99` was separately rebuilt byte-identical to the live class (SHA-256 `985177dce396d88fc54486b80a42169db91deac079ef2052594f2c290b146a69`). Unchanged nested class ABIs were checked and their original bytes kept.
* `preview/CopiMine-W5-ground-fog-preview.png` shows 501 real generated faces per stage against a software-rendered test floor, using the actual fog atlas. It is not a game screenshot or a GPU performance benchmark.
* `run-native.sh <jar> <sha> <baseline|green>` uses an isolated localhost Fabric 26.4 world and a two-player test-only native fixture. Expected RED: the genuinely warned but blocked subject receives Wither. Expected GREEN: that subject does not, still sees LIVE fog, and the genuinely warned reachable control still receives Wither.

Native A/B actually verified: exact baseline `native.baseline.5zUctHR7/runtime.log` reports `WAVE5_BLOCKED_ROUTE_BASELINE_RED trappedWither=true genuineWarning=true`. Exact `wave5-final.jar` with SHA above reports `WAVE5_ROUTE_WITHHELD players=1`, normal LIVE `full=360 remaining=360` and `WAVE5_BLOCKED_ROUTE_PASS fogVisible=true blockedExposure=0 reachableExposure=25` in `native.green.lRnKtR97/runtime.log`; wrapper exited 0 after normal shutdown. The controller used native packets/effects on an isolated local server, not a graphics client. A real-game visual and full event-route acceptance remain separate.
