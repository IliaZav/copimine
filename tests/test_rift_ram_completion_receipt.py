from __future__ import annotations

import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "copimine-end-event/src/me/copimine/endevent/domain"

PROBE = r'''
import java.util.*;
import me.copimine.endevent.domain.RiftRamRecoveryPolicy;
import me.copimine.endevent.domain.RiftRamPolicy;

public class RamCompletionReceiptProbe {
    static Map<String, String> completed() {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("ram.schema", "4");
        data.put("ram.impacts", Integer.toString(RiftRamPolicy.REQUIRED_IMPACTS));
        data.put("ram.complete", "true");
        data.put("ram.defeated", "true");
        data.put("ram.skeleton", UUID.randomUUID().toString());
        data.put("ram.skeleton-spawned", "true");
        data.put("ram.skeleton-defeated", "true");
        data.put("ram.skeleton-movement", "GROUNDED");
        data.put("ram.pillar-impacts", "0");
        for (int ordinal = 1; ordinal <= RiftRamPolicy.PILLAR_COUNT; ordinal++) {
            data.put("ram.swarm." + ordinal, "3.5,64,7.5,2,2");
        }
        return data;
    }

    static void rejects(Map<String, String> data, String expected) {
        try {
            RiftRamRecoveryPolicy.decodeActors(data, RiftRamPolicy.REQUIRED_IMPACTS);
        } catch (IllegalArgumentException failure) {
            if (!expected.equals(failure.getMessage())) {
                throw new AssertionError("expected " + expected + " but saw " + failure.getMessage());
            }
            return;
        }
        throw new AssertionError("accepted a defective completion receipt: " + expected);
    }

    public static void main(String[] args) {
        var accepted = completed();
        RiftRamRecoveryPolicy.decodeActors(accepted, RiftRamPolicy.REQUIRED_IMPACTS);

        var live = completed();
        live.put("ram.active-swarm", UUID.randomUUID().toString());
        rejects(live, "completion-with-live-reinforcements");

        var missing = completed();
        missing.remove("ram.swarm.3");
        rejects(missing, "completion-with-missing-release");

        var pending = completed();
        pending.put("ram.swarm.4", "3.5,64,7.5,2,1");
        rejects(pending, "completion-with-pending-reinforcements");

        var overbooked = completed();
        overbooked.put("ram.swarm.2", "3.5,64,7.5," + (RiftRamPolicy.SWARM_MAX + 1) + "," + (RiftRamPolicy.SWARM_MAX + 1));
        rejects(overbooked, "completion-with-pending-reinforcements");
    }
}
'''


def test_completed_checkpoint_requires_settled_reinforcements(tmp_path: Path) -> None:
    java = tmp_path / "RamCompletionReceiptProbe.java"
    java.write_text(PROBE, encoding="utf-8")
    built = subprocess.run(
        ["javac", "-d", str(tmp_path),
         str(DOMAIN / "RiftRamPolicy.java"), str(DOMAIN / "RiftRamSwarmPolicy.java"),
         str(DOMAIN / "RiftRamRecoveryPolicy.java"),
         str(DOMAIN / "WaveSixPillarSkeletonPolicy.java"), str(java)],
        capture_output=True, text=True,
    )
    assert built.returncode == 0, built.stdout + built.stderr
    ran = subprocess.run(
        ["java", "-cp", str(tmp_path), "RamCompletionReceiptProbe"],
        capture_output=True, text=True,
    )
    assert ran.returncode == 0, ran.stdout + ran.stderr
