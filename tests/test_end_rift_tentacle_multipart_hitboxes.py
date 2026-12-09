"""Verify that the animated Kagune rig is wired into the live Paper routes."""

from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
SOURCE = (
    ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"
).read_text(encoding="utf-8")


def _method(signature):
    start = SOURCE.index(signature)
    opening = SOURCE.index("{", start)
    depth = 0
    for cursor in range(opening, len(SOURCE)):
        if SOURCE[cursor] == "{":
            depth += 1
        elif SOURCE[cursor] == "}":
            depth -= 1
            if depth == 0:
                return SOURCE[start : cursor + 1]
    raise AssertionError(f"unterminated method {signature}")


def test_six_native_sections_are_admitted_before_guardian_slot():
    spawn = _method("private ItemDisplay spawnTentacle(LivingEntity boss, Location requested,\n"
                    "                                      TentacleAnimationPolicy.Kind kind, int slot, Player target)")
    assert spawn.index("spawnTentacleHitRegions(") < spawn.index("guardianDeaths.markAlive(")
    assert "bodySections.get(PermanentKaguneRig.BODY_SECTION)" in spawn
    # The guard has two overloads: the short one delegates, the 7-arg one owns
    # the spawn. Check the whole carrier region, not just the first overload.
    carrier_start = SOURCE.index("private LivingEntity spawnPermanentKaguneCarrier(")
    carrier = SOURCE[carrier_start:SOURCE.index("private boolean spawnTentacleHitRegions(", carrier_start)]
    assert "section.carrierFeet(display.getLocation())" in carrier
    assert "scale.setBaseValue(bodyCarrierScale)" in carrier
    assert "data.set(keyTentacleRegion, PersistentDataType.INTEGER, section.index())" in carrier
    assert "tentacleDisplaysByHitbox.put(carrier.getUniqueId(), display.getUniqueId())" in carrier
    assert "setPersistent(true)" in carrier
    assert "setRemoveWhenFarAway(false)" in carrier
    assert 'addScoreboardTag("clearlag_exclude")' in carrier
    # Six guardians bring 36 carriers into one 3x3 chunk region. ClearLag's
    # hostile limit cancels the tail of that burst unless the spawn reason is
    # exempt, and a cancelled carrier is dead on arrival. CURED is the server's
    # configured exemption, so the spawn must keep it.
    assert "CreatureSpawnEvent.SpawnReason.CURED" in carrier


def test_all_sections_follow_ticks_and_share_one_removal_owner():
    tick = _method("private void tickTentacle(ItemDisplay display,")
    assert "positionTentacleHitRegions(display, state)" in tick
    update = _method("private void positionTentacleHitRegions(ItemDisplay display,")
    assert "state.startedTick()" in update
    assert "scale.setBaseValue(section.carrierScale())" in update
    assert "entity.teleport(feet)" in update
    cleanup = _method("private void removeTentacleHitbox(UUID displayId, String reason)")
    assert "removeTentacleHitRegions(displayId, reason)" in cleanup
    sections = _method("private void removeTentacleHitRegions(UUID displayId, String reason)")
    assert "if (carrierId.equals(primary))" in sections
    assert "tentacleDisplaysByHitbox.remove(carrierId)" in sections
    assert "permanentKaguneCarriersLive(state.entityId())" in SOURCE


def test_accepted_damage_uses_native_damage_after_pose_and_dedup_validation():
    handler = _method("public void onTentacleGuardianDamage(EntityDamageByEntityEvent event)")
    apply = handler.index("applyTentacleGuardianDamage(display, damage, attacker)")
    assert handler.index("event.getFinalDamage()") < apply
    assert handler.index("permanentKaguneContact(display, damager)") < apply
    assert handler.index("tentacleRegionHits.put(receipt, receiptUntil)") < apply
    assert "projectile ? damager.getUniqueId() : attacker.getUniqueId()" in handler


def test_diagnostics_expose_registered_multipart_ids():
    diagnostics = _method("private void handleStructuredTentacleDiagnosticsJson(CommandSender sender)")
    assert 'record.put("hitRegionCount", (int) carriers.stream()' in diagnostics
    assert 'record.put("hitCarrierCount", carriers.size());' in diagnostics
    assert 'record.put("serverHitRegions",' in diagnostics
