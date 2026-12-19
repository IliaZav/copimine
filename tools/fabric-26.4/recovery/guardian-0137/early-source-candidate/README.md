# Guardian I–III, focused integration candidate

Exact baseline 0.13.7+26.4 SHA256 504f57f79877fd58958e3d64810cfe064dfdfbf0753c52e62355248511dd485a.

- I/II: only advertised lanes, fixed maximum warning length (new cover can shorten), native order of first sphere contact. No hidden extension after destroyed cover, no wall stealing the player in front in the same step, no roster-order targeting.
- III: check the shown escape route through real adjacent cells from the actual point of harm; altered approach refuses floor/Ring/Forge damage and requests new map/warning. Do not remove the 100-tick warning or alter 80/20, cooldowns or areas.
- V7 §§9.5/10.5, V7-19/V7-65 still list Phase II ordinary/super/line geysers and gravity; exact 0.13.7 has no active server scheduler for them. This is separate unfinished work, not implied by an unreachable FURNACE branch.

Both targeted pure helpers passed against exact libraries and the separate stock 26.4 GameTestServer printed:
GUARDIAN_GEOMETRY_WORLD_PASS pane contact order / frozen range / newly closed fire-floor egress
Real loaded pane, Survival server player AABBs and a real changed hot approach. No gameplay client, live production, release push or completed encounter. The later exact worktree is still required; apply script is a guarded source-context graft, not stable/released. No decompiled product class or JAR is included. Only integrate the host-dependent changes into the runtime after a full-tree build and review. For smoke compile source helpers and test against exact CopiMine JAR, Mojang 26.4 client/runtime deps, then run with Java25 headless and a fresh disposable world directory.
