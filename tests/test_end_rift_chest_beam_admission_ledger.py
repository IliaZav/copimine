"""Exercise the actual chest beam damage adapter with rejected Paper damage."""

import subprocess

from tests.test_guardian_heavy_dispatch_adapter import MONOLITH, SOURCES, _method


def test_body_cover_and_rejected_damage_use_the_live_attempt_ledger(tmp_path):
    source = MONOLITH.read_text(encoding="utf-8")
    contacts = _method(source, "private void applyChestBeamContacts(")
    probe = tmp_path / "GuardianBeamContactProbe.java"
    probe.write_text(
        """
import java.util.*;
import me.copimine.endevent.domain.ChestBeamPolicy;
public class GuardianBeamContactProbe {
    static final class EndRiftAiPolicy {
        enum BossSpell { CHEST_BEAM }
    }
    record Location(String world, double x, double y, double z) {
        String getWorld() { return world; }
        double getX() { return x; }
        double getY() { return y; }
        double getZ() { return z; }
    }
    record Player(UUID id, Location torso, boolean allowed) {
        UUID getUniqueId() { return id; }
        String getWorld() { return torso.world; }
    }
    static final class ChestBeamCast {
        final Object boss = new Object();
        final Map<UUID, Integer> nextHitAttempt = new HashMap<>();
        final ChestBeamPolicy.Aim aim = ChestBeamPolicy.aimAt(0, 0, 0, 0, 0, 26);
        int attempted, accepted;
    }
    ChestBeamCast bossChestBeam = new ChestBeamCast();
    List<Player> active = new ArrayList<>();
    int impact;
    List<Player> activeBossParticipants() { return active; }
    boolean isLastSealMajorTarget(Player player) { return player.allowed; }
    static Location bossTargetTorso(Player player) { return player.torso; }
    boolean hasProjectileBlockLineOfSight(Location chest, Location torso) { return torso.z != 4; }
    boolean applyBossAbilityDamage(Object boss, Player player, double damage) { return player.torso.z != 3; }
    void renderBossContactImpact(Object boss, Player player, EndRiftAiPolicy.BossSpell spell) { impact++; }
    static Player player(int id, String world, boolean allowed) {
        return new Player(new UUID(0, id), new Location(world, 0, 0, id), allowed);
    }
    static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    public static void main(String[] args) {
        var probe = new GuardianBeamContactProbe();
        probe.active = List.of(player(1, "other world", true), player(2, "arena", false),
                player(3, "arena", true), player(4, "arena", true), player(5, "arena", true),
                player(9, "arena", true));
        var cast = probe.bossChestBeam;
        var chest = new Location("arena", 0, 0, 0);
        probe.applyChestBeamContacts(cast, chest, 8, 50);
        check(cast.attempted == 2 && cast.accepted == 1 && probe.impact == 1,
                "cover, world, leash and the clip reject before damage");
        for (int tick = 51; tick < 70; tick++) probe.applyChestBeamContacts(cast, chest, 8, tick);
        check(cast.attempted == 2 && cast.accepted == 1, "a rejected hit cannot retry every server tick");
        probe.applyChestBeamContacts(cast, chest, 8, 70);
        check(cast.attempted == 4 && cast.accepted == 2, "new interval records a fresh attempt");
        probe.bossChestBeam = new ChestBeamCast();
        probe.applyChestBeamContacts(cast, chest, 8, 90);
        check(cast.attempted == 4 && cast.accepted == 2, "stale ownership supplies no more contacts");
    }
}
""".replace("    public static void main", contacts + "\n    public static void main", 1),
        encoding="utf-8",
    )
    subprocess.run(["javac", "-d", str(tmp_path), "-sourcepath", str(SOURCES), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "GuardianBeamContactProbe"], check=True)
