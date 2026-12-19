# CopiMine / Wave III & IV — 0.14.9 scoped delta
Base: exact production 0.14.8+26.4 / SHA-256 `8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df`.
W3 uses the tracked recovery Java. W4 source reconstruction from exact JAR is reproducible with `reconstruct-wave4.py` and the archived audit class reconstruction; this avoids replacing unrelated server code. Renderer patch reads exact bytecode and changes one verified arithmetic sequence per renderer; no mappings, frame layout, packet ID, data format, existing elite/obelisk mesh or event-wide objects altered.

- W3: a holder must have finished loading, support the in-game frame and have been sent this portal's scene for the exact current session. A player with only a shared UUID is not the previous session. Those without a frame cannot capture or become targets of the new Giant/ordinary attacks. Existing 100 uninterrupted supported-floor ticks, 36 opening and 44 closing, mandatory Giant and persisted receipts remain.
- W4: at charge (existing 18 ticks) a ready scene viewer is committed. At release, recheck that same session and line of sight; only then snapshot its current position and launch a straight swept-collision orb. Losing the subject/LOS cancels; no change of target. Collision and parry reject unready or post-launch observers; valid reflected shots carry the exact reflector session. Existing terrain-first/floor and active caps remain. Existing obelisk mesh is not replaced; adjusted already-authored warm charge, cool reflect and matte idle pixels without alpha changes. Solo/duo native count remains three; higher configured dosage unchanged.
- Both renderer clocks preserve sub-tick precision above 2^24 world ticks with no extra sampling. W3 portal membrane remains a dark material with a thin view-adaptive edge and subdued depth against existing charcoal stone; 3 lookups, no new dependencies. Same original opacity and visibility model with a bounded antialiasing edge. No claims of client GPU FPS, original production terrain acceptance, or a deploy.

## Reproduce / verify
```bash
bash build.sh
python3 combine.py ../runtime/release.jar out/wave34-overlay.jar out/wave34-candidate.jar
python3 make-scope.py ../runtime/release.jar out/wave34-overlay.jar out/wave34-candidate.jar
bash run-native.sh ../runtime/release.jar 8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df 3 baseline
bash run-native.sh out/wave34-candidate.jar ce56c1bcba015e3419c66031d02959ffa61ecfa5c52db81c117391a2ed90647a 3 green
bash run-native.sh ../runtime/release.jar 8f7546902a8ff52a3345f7be327b4c8b19e7d705f87e877ca433d17a9a5fe1df 4 baseline
bash run-native.sh out/wave34-candidate.jar ce56c1bcba015e3419c66031d02959ffa61ecfa5c52db81c117391a2ed90647a 4 green
```
Only one Minecraft process at a time in this scope. The overlay contains 13 entries (2 new and 11 replacements; no removals), artifact SHA `d8b5cf82c57860061039f7d0076153f259a9273a2c69633241fc364b5f05e13e`. See out/wave34-scope.json for per-entry release and candidate digest, and out/shader-spirv.log and out/shader-mesa.log for offscreen compilation. `out/Wave-III-IV-exact-mesh-offline.png` is a rough offline rendering of native meshes and candidate atlases, not a Minecraft screenshot.
