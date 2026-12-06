#!/usr/bin/env python3
"""Guards the plugin-disable Lifecycle contract for the Last Seal arena.

Defect (prod 2026-12-06 16:50): onDisable() called restoreLastSealArena(),
which called beginRestorationSeal(), which registered a repeating task on a
plugin that Paper had already marked disabled. Paper throws
IllegalPluginAccessException, failLastSealRestoration() writes
LAST_SEAL_ARENA_RESTORE_REQUIRED, and the server reboots into
phase=RECOVERY_REQUIRED with the event locked.

The contract the code must keep:
  * while disabling, a seal ticker is never registered;
  * the exact original BlockData is still restored;
  * a failure is still surfaced (RECOVERY_REQUIRED), never swallowed.
"""
from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "copimine-end-event" / "src" / "me" / "copimine" / "endevent" / "CopiMineEndEvent.java"


def body_of(text: str, signature: str) -> str:
    """Returns the brace-matched body that follows ``signature``."""
    start = text.index(signature)
    brace = text.index("{", start)
    depth = 0
    for index in range(brace, len(text)):
        char = text[index]
        if char == "{":
            depth += 1
        elif char == "}":
            depth -= 1
            if depth == 0:
                return text[brace:index + 1]
    raise AssertionError(f"unterminated body for {signature}")


def _source() -> str:
    return SOURCE.read_text(encoding="utf-8")


def test_disable_skips_task_registration_but_still_restores() -> None:
    text = _source()
    begin = body_of(text, "private void beginRestorationSeal()")
    assert "runTaskTimer" in begin, "the normal restoration path still needs its ticker"
    assert "if (!pluginDisabling)" in begin, (
        "beginRestorationSeal must not register a ticker while the plugin is disabling"
    )
    guarded = body_of(begin, "if (!pluginDisabling)")
    assert "runTaskTimer" in guarded, (
        "the ticker registration must sit inside the disable guard"
    )
    outside = begin.replace(guarded, "", 1)
    assert "runTaskTimer" not in outside, (
        "no ticker may be registered on the disabling path"
    )
    # A handle assigned while no task exists would make endRestorationSeal
    # cancel nothing and leave the seal looking active forever.
    assert begin.count("restorationSealTask = holder[0]") == 1, (
        "the task handle must be assigned exactly once, inside the guard"
    )
    assert "restorationSealTask = holder[0]" in guarded, (
        "no task handle may be stored on the disabled path"
    )


def test_disable_flag_is_raised_before_restoration() -> None:
    text = _source()
    assert re.search(r"private\s+boolean\s+pluginDisabling\s*;", text), (
        "pluginDisabling must be a plugin field so both paths can read it"
    )
    disable = body_of(text, "public void onDisable()")
    assert "pluginDisabling = true" in disable
    assert "restoreLastSealArena()" in disable, "onDisable must still restore the arena"
    assert disable.index("pluginDisabling = true") < disable.index("restoreLastSealArena()"), (
        "the flag has to be raised before the restoration call, not after"
    )


def test_restoration_failure_still_forces_recovery() -> None:
    text = _source()
    restore = body_of(text, "private boolean restoreLastSealArena()")
    assert "lastSealArena.restore()" in restore, (
        "the disable path must still put the exact original blocks back"
    )
    fail = body_of(text, "private void failLastSealRestoration(Exception error)")
    assert "RECOVERY_REQUIRED" in fail and "LAST_SEAL_ARENA_RESTORE_REQUIRED" in fail, (
        "a genuine restoration failure must still lock the event; never silently continue"
    )
