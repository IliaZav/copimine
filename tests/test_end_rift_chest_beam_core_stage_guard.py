"""Keep normal and mobile-final beam dispatch on the grounded cast entry."""

from tests.test_guardian_heavy_dispatch_adapter import MONOLITH, _method


def test_beam_dispatch_branches_before_the_generic_telegraph():
    source = MONOLITH.read_text(encoding="utf-8")
    dispatch = _method(source, "private boolean castCurrentBossSpell(LivingEntity boss, EndRiftAiPolicy.BossSpell spell,")
    telegraph = _method(source, "private boolean telegraphBossSpell(")
    assert dispatch.index("startChestBeam(boss, target, forced)") < dispatch.index("telegraphBossSpell(boss")
    assert "CHEST_BEAM" not in telegraph


def test_beam_owns_the_current_ground_location_and_releases_it_at_terminal():
    source = MONOLITH.read_text(encoding="utf-8")
    start = _method(source, "private boolean startChestBeam(")
    tick = _method(source, "private void tickChestBeam(")
    stop = _method(source, "private void stopChestBeam(")
    assert "Location stand = boss.getLocation()" in start
    assert "legalChestBeamStand(boss, stand)" in start
    assert "teleport" not in start and "teleport" not in tick
    assert "Bukkit.getPlayer(cast.target)" in tick
    assert 'stopChestBeam("target-lost")' in tick
    assert "releaseBossCastMobility(cast.boss" in stop
    assert "eventTickCounter + ChestBeamPolicy.COOLDOWN_TICKS" in stop
