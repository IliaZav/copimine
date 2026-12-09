"""Wand-based mob picking: pure policy and session state.

The editor lets a builder point the wand at a live mob instead of typing a
template id. These probes run the shipped ``MobPickPolicy`` and ``EditorSession``
so the ambiguous-base-type resolution and the wave tracking cannot silently
regress.
"""
from pathlib import Path

import pytest

from tests.dungeon_probe import compile_core, compile_fixture, run_fixture

ROOT = Path(__file__).resolve().parents[1]

MOB_PICK_SOURCE = r'''
import java.util.*;
import me.copimine.dungeon.domain.*;
import me.copimine.dungeon.editor.EditorSession;
import me.copimine.dungeon.editor.EditorTarget;

public class MobPickProbe {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        // ---- ambiguous vanilla base types --------------------------------
        List<MobTemplate> zombies = MobPickPolicy.candidates("ZOMBIE");
        check(zombies.size() == 3, "a zombie maps to every zombie template");
        check(zombies.contains(MobTemplate.RIFT_GIANT), "the Rift giant is offered");
        check(zombies.contains(MobTemplate.ELITE_ZOMBIE), "the elite zombie is offered");
        check(zombies.contains(MobTemplate.ORDINARY_ZOMBIE), "the ordinary zombie is offered");

        List<MobTemplate> breeze = MobPickPolicy.candidates("minecraft:breeze");
        check(breeze.equals(List.of(MobTemplate.RIFT_BREEZE)),
                "a namespaced breeze resolves to the single dungeon template");
        check(MobPickPolicy.candidates("warden").equals(List.of(MobTemplate.ARENA_WARDEN)),
                "base type matching is case-insensitive");
        check(MobPickPolicy.candidates("PLAYER").isEmpty(), "players are not a template");
        check(MobPickPolicy.candidates("").isEmpty(), "blank input resolves to nothing");
        check(MobPickPolicy.candidates(null).isEmpty(), "null input resolves to nothing");

        // ---- bounded counts ----------------------------------------------
        check(MobPickPolicy.increment(0) == 1, "the first pick adds one");
        check(MobPickPolicy.increment(200) == 200, "a pick cannot exceed the wave limit");
        check(MobPickPolicy.decrement(0) == 0, "a decrement cannot go negative");
        check(MobPickPolicy.decrement(3) == 2, "a decrement removes one");
        check(MobPickPolicy.adjust(198, 5) == 200, "relative edits are clamped high");
        check(MobPickPolicy.adjust(2, -5) == 0, "relative edits are clamped low");

        // ---- wave selection follows the room ------------------------------
        UUID actor = UUID.randomUUID();
        EditorSession session = new EditorSession(actor, "builder");
        check(session.selectedWaveIndex() == -1, "no wave is chosen initially");
        session.selectRoom("room-a");
        session.selectWave(2);
        check(session.selectedWaveIndex() == 2, "a wave can be chosen");
        session.selectRoom("room-a");
        check(session.selectedWaveIndex() == 2,
                "re-selecting the same room keeps the wave, so an inspection does not drop it");
        session.selectRoom("room-b");
        check(session.selectedWaveIndex() == -1, "a different room clears the wave");
        session.setTarget(EditorTarget.room("room-b"));
        session.selectWave(1);
        check(session.selectedWaveIndex() == 1, "re-targeting the same room keeps the wave");
        session.setTarget(EditorTarget.room("room-c"));
        check(session.selectedWaveIndex() == -1, "targeting a different room clears the wave");
        session.selectWave(0);
        session.selectRoom("room-a");
        check(session.selectedWaveIndex() == -1, "moving back to another room clears the wave");
        session.selectWave(0);
        session.clearTarget();
        check(session.selectedWaveIndex() == -1, "clearing the target clears the wave");
    }
}
'''


@pytest.fixture(scope="module")
def core(tmp_path_factory):
    return compile_core(tmp_path_factory.mktemp("dungeon-mob-pick"))


def test_wand_mob_pick_policy(core, tmp_path):
    compile_fixture(tmp_path, core, MOB_PICK_SOURCE, "MobPickProbe")
    assert run_fixture(core, "MobPickProbe").strip() == ""
