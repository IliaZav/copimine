"""Keep late Wave 2 Endermen behind their server-authored phantom warning."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
EVENT = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"


def _declaration(source: str, signature: str) -> str:
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for index in range(opening, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                return source[start:index + 1]
    raise AssertionError(f"unterminated production method: {signature}")


def test_the_opening_group_waits_for_its_phantom_warning() -> None:
    source = EVENT.read_text(encoding="utf-8")
    tick = _declaration(source, "private void tickCurrentHuntObjective(")

    # The warning is armed from the authored last second of the cinematic and
    # must not be skipped by a lag jump: the intro clock may advance past the
    # exact millisecond, and the mandatory materialisation still owes a warning.
    assert "tryBeginWaveTwoPhantomActivation(core.getWorld(), core, waveSpawnSchedule.getFirst(), 1)" in tick
    assert "waveTwoIntroAgeMillis() >= warningAt" in tick, (
        "an exact-tick comparison lets a lagging server skip the obligatory warning"
    )
    assert tick.index("waveTwoIntroAgeMillis() >= warningAt") < tick.index(
        "spawnNextWaveGroup(core.getWorld(), core)"
    ), "the warning has to be armed before the opening group is released"

    body = _declaration(source, "private boolean spawnNextWaveGroup(")
    # A group that fields Endermen must not spawn an ordinary body while the
    # authored warning (or its reserved, targetable actor) is still in flight.
    guard = body[body.index("waveTwoPhantomWarningTask != null"):]
    assert "return false;" in guard, (
        "a refused phantom activation must defer the group instead of spawning the Enderman silently"
    )
    assert guard.index("return false;") < guard.index("spawnWaveGroup("), (
        "the in-flight guard has to run before any body is spawned"
    )
