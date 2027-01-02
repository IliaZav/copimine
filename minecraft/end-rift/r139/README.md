# CopiMine R139 (Minecraft 26.4 / Fabric)

R138 input SHA-256: 751442c7e8783a3cd101c47d748047b9cddbd7ec2bb912b6de83da8c1523a398.
Initial combined test artifact SHA-256: 22636310039f2ff08790ad631032457fb7eab879ab1a0d97074cc1dccee8722e. Final R139 SHA-256: fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c (79,898,221 bytes; same 3,983 entries; 41 changed/new entries relative to R138). The final artifact differs only in the CalderaDuel.sound method body, fixing the active phase-III buff stop/shutdown crash. Existing module ID, icon, developer name, 73 auth/anti-cheat entries and all four nested JARs byte-preserved. The two metadata additions are scoped server/client mixin configurations.

## Changes
- Wave IV: 6–9 obelisks depending on roster (three additional; existing saved layouts preserved). Six signed masonry sockets are used where available; any additional towers are entity-only and never expand block editing rights. 20 opening defenders and eight after every distinct destruction, including the last. Real damage and synchronized strong radial impulse; last defenders persist until defeated. Actual native reflected projectiles use linear client physics and continuous visual interpolation, matching authoritative motion.
- Wave V: opening spawn no longer waits for the introductory timer or the exact physical fog layer. Admitted practice-mode Creative players can see the first pack without progressing the fight; legitimate survival combat, pause, shelter checks and receipts are unchanged. The intended compact route still excludes VI.
- Boss II: more frequent genuine geyser casts with unchanged warning windows. Actual shallow vanilla lava is confined to scoped originally empty cells; the persistent chunk journal restores only owned warning blocks and handles crash recovery.
- Boss III: idle wrist links remain visible; native lash contacts retain existing anti-duplicate logic. Outgoing base damage +25%, Guardian fire cleared during III and transition. Temporary magma is not accepted as permanent refuge; stale kiln flood cannot override current safe cells.
- Boss IV: remove constant non-hazard decorative runes and rays, keep meaningful grip links and actual warnings. Reduce redundant solid fill and victory flash. Correct camera self-culling at first-person return. Existing choreography, authoritative damage and arena geometry remain unchanged.

## Merged checks (initial artifact, then scoped final regression)
- W1: 29 escorts + carrier, 20 hunters, completed charge checkpoints held at 75/150 ticks, 16 genuine damage events did not interrupt, exactly one delivery and ledger receipt.
- W2: 2 signed solo-owner peers, 168 genuine deaths; boundary pause 2,505 ticks, independent peer progress, correct rejoin, no post-completion spawns.
- W3: 3 peers, 398 genuine trail packets, correct reset/capture receipt, no guest leakage.
- W4: Solo 6 towers/18 native return receipts/68 distinct defenders, simultaneous final two destroyed once each; 13-person 9 towers/27 returns/92 distinct defenders, nine explosion packets, eight actual large motion packets, no guest blasts. R138 three-tower saved layout resumes unchanged under R139.
- W5: 2 participants, first pack on tick 9, five cycles, 594 genuine hits and 34 negative admission checks. Direct VII after the intermission seals; no W6.
- Boss II/III: 3 participants, 13 warning windows and 820 physical lava placements, no surviving warnings after activation/abort. Native wrist chain links and lash hits verified; unplanned external edit preserved. Forced halt with live warning lava: fresh process restored AIR and retained externally placed GOLD in the same chunk.
- Boss IV: 1,655 native rendering assertions and 328 camera samples, no false self-render; actual cross/implosion warning footprint unchanged.

- Final lifecycle regression: a real forge buff was active at administrative stop and at shutdown; the original merged build threw a null-roster exception, the final build released its actors and modifiers and both shutdown paths completed. Active-phase sound packets unaffected. Final exact signed gameplay repeated W4 and II/III with zero in-scenario flags; IV has an existing, separately investigated legitimate NoSlow discrepancy. No checks, thresholds or exemptions changed.

The release QA uses disposable worlds with synthetic test identities. The user-facing screenshots, signed private test harness and world state are not part of this public handoff. No claim is made that the owner's live visual acceptance has already occurred.
