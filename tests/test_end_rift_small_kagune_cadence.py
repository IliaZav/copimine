"""V7 implementation removes standalone summons and protects existing fall leases."""
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MONOLITH = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"


def source():
    return MONOLITH.read_text("utf-8")


def method(text, name):
    start = text.index(name)
    open_brace = text.index("{", start)
    depth = 0
    for index in range(open_brace, len(text)):
        if text[index] == "{":
            depth += 1
        elif text[index] == "}":
            depth -= 1
            if depth == 0:
                return text[start: index + 1]
    raise AssertionError("unbalanced " + name)



def test_no_standalone_summons_on_tick_or_restart():
    text = source()
    tick = method(text, "private void tickBoss()")
    assert "tickSmallKaguneSpawner" not in tick
    assert "spawnSmallKaguneBatch(" not in text
    assert "smallKaguneRecovery().restore(" not in text


def test_cocoon_break_retires_temporary_actors_and_preserves_fall_protection():
    collapse = method(source(), "private void beginCocoonFall(")
    assert "TentacleAnimationPolicy.Kind.SMALL" in collapse
    assert "removeTentacle(state.entityId()" in collapse
    assert "wave6AnchorFallLeases.put" in collapse
