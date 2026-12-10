"""W7-SEQ — the sequential Wave 7 route must keep every planned actor.

Live evidence (server log generation 31..33, event a6b5215d):

    END_RIFT_NAMED_WAVE7_TRIALS_READY ... route=[WARDEN, PERSONAL_ECHO, ...]
    END_EVENT_STATE forced=RECOVERY_REQUIRED reason=WAVE7_NAMED_ACTOR_UNAVAILABLE:PERSONAL_ECHO
    END_EVENT_STATE forced=RECOVERY_REQUIRED reason=WAVE7_SEQUENTIAL_NEXT_ACTOR_START_FAILED:WARDEN

The Warden was defeated, the route advanced to PERSONAL_ECHO, and the very
next pass could not find the duel record it had just created. This probe
compiles the real controller and reproduces the exact sequence so the failure
is a test, not a live server discovery.
"""

from pathlib import Path
import subprocess


ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / "copimine-end-event/src/me/copimine/endevent/runtime"
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"


def test_sequential_route_keeps_the_next_planned_echo_duel(tmp_path):
    probe = tmp_path / "Wave7SequentialProbe.java"
    probe.write_text(
        r'''
import java.util.*;
import me.copimine.endevent.runtime.RealitySplitTrialController;
import me.copimine.endevent.runtime.RealitySplitEchoDuelState;
import me.copimine.endevent.domain.*;

public class Wave7SequentialProbe {
    static int checks = 0;
    static void require(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        RealitySplitTrialController controller = new RealitySplitTrialController();
        UUID eventId = UUID.randomUUID();
        long generation = 31L;
        UUID player = UUID.randomUUID();
        Set<UUID> owners = Set.of(player);
        ChamberIsolationPolicy.Assignment assignment =
                new ChamberIsolationPolicy.Assignment(1, Map.of(player, 0));
        List<RealitySplitTrialController.NamedTrial> route = List.of(
                RealitySplitTrialController.NamedTrial.WARDEN,
                RealitySplitTrialController.NamedTrial.PERSONAL_ECHO,
                RealitySplitTrialController.NamedTrial.MOBILE_MARKSMAN,
                RealitySplitTrialController.NamedTrial.RIFT_ARCHMAGE);

        controller.beginNamed(eventId, generation, assignment, route);
        var ready = controller.namedSnapshot();
        require(ready.trials().size() == 1, "exactly one trial is presented at a time");
        require(ready.trials().get(0).trial() == RealitySplitTrialController.NamedTrial.WARDEN,
                "the route starts with the Warden");

        // Mark the Warden complete, then advance exactly as the live server does.
        var warden = new RealitySplitTrialController.NamedTrialState(
                0, RealitySplitTrialController.NamedTrial.WARDEN,
                RealitySplitTrialController.Stage.COMPLETE, owners, Map.of());
        controller.restoreNamed(eventId, generation, assignment,
                new RealitySplitTrialController.NamedData(
                        eventId, generation, route, Map.of(0, warden)));

        require(controller.advanceSequentialTrial(eventId, generation,
                        RealitySplitTrialController.NamedTrial.WARDEN),
                "the completed Warden must advance the route");

        var advanced = controller.namedSnapshot();
        require(advanced.trials().size() == 1, "still one live trial");
        var echo = advanced.trials().get(0);
        require(echo.trial() == RealitySplitTrialController.NamedTrial.PERSONAL_ECHO,
                "the route advances to the personal Echo");
        // The adapter's own actor pass must see it, not only the raw map.
        var presentable = controller.presentableNamedTrials();
        require(presentable.size() == 1 && presentable.get(0).trial()
                        == RealitySplitTrialController.NamedTrial.PERSONAL_ECHO,
                "the next trial must be presentable to the start pass");

        // The live failure: the next ensure pass reports duel-record-missing.
        var duels = advanced.personalEchoDuels().get(echo.chamber());
        require(duels != null, "the personal Echo must keep its duel roster");
        require(duels.containsKey(player), "every owner keeps a planned duel record");

        // The cell plan the adapter allocates actors from must agree with it.
        var cells = controller.echoDuelCells(echo.chamber());
        require(cells.size() == echo.owners().size(),
                "one Echo cell per owner, got " + cells.size() + " cells for "
                        + echo.owners().size() + " owners");
        for (var cell : cells) {
            var record = duels.get(cell.owner());
            require(record != null, "cell " + cell.ordinal() + " has no duel record");
            require(record.lifecycle() == RealitySplitEchoDuelState.Lifecycle.PLANNED,
                    "a fresh duel is planned, not complete");
            require(record.eventId().equals(eventId), "the duel belongs to this event");
            require(record.attemptGeneration() == generation, "the duel belongs to this generation");
            require(record.room() == echo.chamber(), "the duel belongs to this room");
        }

        System.out.println("PASS wave7 sequential kept " + checks + " checks");
    }
}
''',
        encoding="utf-8",
    )
    sources = [
        RUNTIME / "RealitySplitTrialController.java",
        DOMAIN / "EchoScalingPolicy.java",
        RUNTIME / "RealitySplitEchoDuelState.java",
        DOMAIN / "ChamberIsolationPolicy.java",
        DOMAIN / "Wave7EchoDuelCellPolicy.java",
        DOMAIN / "Wave7TrialRoutePolicy.java",
        DOMAIN / "Wave7RoomLayoutPolicy.java",
        DOMAIN / "wave7" / "EchoBehaviorStrategy.java",
        DOMAIN / "wave7" / "EchoLoadoutState.java",
    ]
    compiled = subprocess.run(
        ["javac", "-encoding", "UTF-8", "-d", str(tmp_path), *map(str, sources), str(probe)],
        capture_output=True,
        text=True,
    )
    assert compiled.returncode == 0, compiled.stdout + compiled.stderr
    executed = subprocess.run(
        ["java", "-cp", str(tmp_path), "Wave7SequentialProbe"],
        capture_output=True,
        text=True,
    )
    assert executed.returncode == 0, executed.stdout + executed.stderr
    assert "PASS wave7 sequential" in executed.stdout
