# CopiMine Fabric 26.4 · 0.15.2

The checked input for this incremental release is the combined JAR from commit `c1d05f3415383aa0e4ecdc76d3bb30d0985d66c4`. Rebuild that version in its own checkout with the SDK described in releases/civic-0151 if it isn't already available. All commands below run from the repository root using Java 25.

```
python releases/civic-0152/build.py SDK COPIMINE_0151
python releases/civic-0152/verify.py COPIMINE_0151 COPIMINE_0152
python releases/civic-0151/test/link.py SDK PRISM_HOME COPIMINE_0152
```

The two separate server extensions for Photo Maps and Defense Observe use the same class files with the exact dependency version changed to 0.15.2+26.4. The client archive contains the combined mod only.

## Changes for testers

- /cmadmin opens the menu. The All Players section applies food or health only to authenticated, living, nonspectator players outside End Rift. Target selection has no effect on those two commands. Each requires confirmation.
- The signal bell recognizes the actual chest instance. Shift-use the same chest a second time after cooldown to remove the watch. The watch ends on unload, disconnect or removal. Empty scans preserve the cooldown. Duplicate signals for that chest are suppressed for three seconds.
- Bows consume ordinary arrows from the offhand before inventory slots. The bridge can draw cobblestone from either location. An unsupported or liquid obstacle ends the bridge. Explosive arrows retain collision and line-of-sight checks and resolve at most 24 nearby targets.
- The high-detail collapse rim now separates and folds down at its recorded cell. The face count per seam stays fixed. The previous release's low detail exclusion remains.
- Native player acceptance is pending. The server diagnostic uses no clients. Its empty-party siege placement and Wave VII receipt cannot prove real multiplayer combat, timing, shader output or visual quality.

Combined SHA-256 `c20b981dd7d3bae6b7a6fb2b60e16f4a0f378a8a0b10f0aaf5a63a51fbb2f87a`.
