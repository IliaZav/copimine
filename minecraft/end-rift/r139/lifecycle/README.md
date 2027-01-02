# Phase-III end-of-run lifecycle

If a phase-III forge buff was still active when the administrator ended the run, the buff teardown tried to address sound packets to the now-removed player roster. This happened in the ordinary end-tick listener and again from the shutdown listener. Neither a sound failure nor an empty roster should skip removal of the buff or cleanup of the encounter.

The offline patcher changes only `CalderaDuel.sound(Vec3, SoundEvent, float, float)`. An absent host/run has no audience, so the method returns without broadcasting a positional fallback sound. When a run exists, the normal sound distribution remains as before. No anticheat, damage, movement, cleanup or roster implementation is replaced.

Build on the exact initial R139 input (22636310039f2ff08790ad631032457fb7eab879ab1a0d97074cc1dccee8722e) with Python 3, JDK 25 and the project's existing ASM libraries:

```
python build_lifecycle.py initial-r139.jar corrected-r139.jar /path/to/26.4/lab /path/to/jdk25
```

The builder refuses a different input, preserves the existing archive entries and verifies that CalderaDuel.class is its sole changed entry. The tested output SHA-256 is fa5162e5ce090ce86d8e9a9011a8b8a3b591cefdb42bc599a89e20794deb8f7c.

Native test: activate the real third-phase forge buff and independently verify the speed modifier and delivery of a normal spell sound. Cancel the live practice via the normal administrative stop. The original candidate crashed in this case and repeated the exception during shutdown. The corrected candidate removed the modifier, released the actor and effects, allowed another phase-III practice, and passed normal shutdown with a second active buff; cleanup was verified at SERVER_STOPPED. The ordinary on-screen user's session was not used for this test.
