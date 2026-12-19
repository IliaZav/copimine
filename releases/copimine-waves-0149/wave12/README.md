# CopiMine 0.14.9 · Waves I–II

Candidate layer over 0.14.8+26.4 pinned at SHA-256 `8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df`. Fabric Loader 0.20.1 / Java 25. No new runtime dependency, network packet, mob model, sound, wave timer, damage or economy change.

- **Wave I:** a repeated native START from the same holder/origin preserves independently confirmed progress; cancel/release/new origin still clear it. Owner-only server Fx remains owner-only; both sides test real block colliders. Low-profile quartz prism with four knots uses server-confirmed four confirmed hold bands (the first begins on an accepted tick). No text, screen overlay, glow, sector or client-predicted charge. Existing baseline requires continuous charging and already handles damage/range/LOS cancellation.
- **Wave II:** keep the original native model visible if the death scene cannot issue a real witness receipt (unnegotiated/mixed party, lack of receipt, scene budget, or early phase cleanup). Retain stock contact/death authority and server warning/impact/death timeline. Two client callbacks advance existing scenes from the original long world time, not an already rounded float. A fragmented ash crescent replaces only the full-width sleeve of the confirmed rupture; it honors the original terrain aperture, same atlas without new flashing effects, and has low-detail geometry.

From this directory:

```bash
bash build.sh /path/to/exact-runtime /path/to/release.jar /path/to/waves12-overlay.jar
bash preflight/run.sh /path/to/exact-runtime /path/to/waves12-overlay.jar
```

The build pins the known exact JAR, demonstrates the repeated-START regression on that JAR, reruns the same test against the patch, verifies deterministic geometry/stages/long-clock/receipt branches, then emits a standalone candidate + explicit entry/config allowlist for composition. The prelaunch fixture runs isolated KnotServer and KnotClient, forces JVM resolution of all six mixin targets before exit, checks successful real fabric transformation, and does not start a world or open a window. This is linkage evidence, not proof of natural five-player balance or actual rendered graphics. Keep full release-gameplay logs and acceptance separately.
