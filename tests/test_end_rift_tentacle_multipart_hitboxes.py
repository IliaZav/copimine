"""V7 §14.3: the permanent Kagune exposes aimable sections, not one giant box.

The pure geometry and lean rules are executed by ``TentacleHitRegionPolicyTest``
in the Java gate. This module checks the production wiring that makes those
sections real: they are spawned only for permanent defenders, map back to the
display health ledger, follow animation state changes, are removed with the
display, and a single swing that touches neighbouring pieces resolves once.
"""

from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"
POLICY = (
    ROOT
    / "copimine-end-event/src/me/copimine/endevent/domain/TentacleHitRegionPolicy.java"
)


def _method(source: str, signature: str) -> str:
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 0
    for cursor in range(opening, len(source)):
        if source[cursor] == "{":
            depth += 1
        elif source[cursor] == "}":
            depth -= 1
            if depth == 0:
                return source[start : cursor + 1]
    raise AssertionError(f"unterminated method: {signature}")


def test_policy_defines_four_overlapping_sections():
    text = POLICY.read_text(encoding="utf-8")
    assert "PERMANENT_REGION_COUNT = 4" in text
    assert "MIN_REGION_WIDTH_BLOCKS" in text
    assert "leanFraction" in text
    assert "forwardOffset" in text


def test_permanent_spawn_creates_pose_aligned_regions():
    source = SOURCE.read_text(encoding="utf-8")
    spawn = _method(
        source,
        "private ItemDisplay spawnTentacle(LivingEntity boss, Location requested,\n"
        "                                      TentacleAnimationPolicy.Kind kind, int slot, Player target)",
    )
    assert "if (permanentGuardian) {" in spawn
    assert "spawnTentacleHitRegions(display, official, Math.max(0, slot), guardianMaxHealth," in spawn
    assert "hitbox.getUniqueId());" in spawn

    regions = _method(
        source,
        "private void spawnTentacleHitRegions(ItemDisplay display, boolean official,",
    )
    # Every section is independently selectable and resolves to the same
    # display, slot and health ledger as the mother carrier.
    assert "keyTentacleDisplay" in regions
    assert "keyTentacleRegion" in regions
    assert "keyTentacleHealth" in regions
    assert "keyTentacleMaxHealth" in regions
    assert "setAI(false)" in regions
    assert "setInvulnerable(false)" in regions
    # Unnamed non-persistent mobs are despawned/swept within a minute, which
    # silently emptied the sections while the named body survived.
    assert "setPersistent(true)" in regions
    assert "setRemoveWhenFarAway(false)" in regions
    assert 'addScoreboardTag("clearlag_exclude")' in regions
    # The legacy body carrier is the middle centre column, so it cannot
    # swallow a swing aimed at another section.
    assert "region.index() == 1 && lateral == 0.0D && bodyCarrier != null" in regions
    # A Giant is 3.6x12, so a single box cannot be 2.95 wide and 2.5 tall at
    # once. The section is covered by narrow, laterally tiled columns.
    assert "TentacleHitRegionPolicy.lateralOffsets(region)" in regions
    assert "tentacleRegionLocation(display, region, lateral)" in regions


def test_section_boxes_are_centered_on_the_authored_section():
    source = SOURCE.read_text(encoding="utf-8")
    locate = _method(
        source,
        "private Location tentacleRegionLocation(ItemDisplay display,\n"
        "                                            TentacleHitRegionPolicy.Region region,\n"
        "                                            double lateral)",
    )
    # spawn() anchors an entity at its feet; the section centre is the middle
    # of the box, so the anchor must be dropped by half the carrier height.
    assert "region.centerY() - halfHeight" in locate
    assert "TentacleHitRegionPolicy.GIANT_HEIGHT_BLOCKS" in locate
    assert "TentacleHitRegionPolicy.carrierScale(region) / 2.0D" in locate


def test_regions_follow_state_and_are_removed_with_the_display():
    source = SOURCE.read_text(encoding="utf-8")
    set_state = _method(
        source,
        "private void setTentacleState(ItemDisplay display, TentacleAnimationPolicy.State next,",
    )
    assert "positionTentacleHitRegions(display, canonical);" in set_state

    cleanup = _method(
        source,
        "private void removeTentacleHitbox(UUID displayId, String reason)",
    )
    assert "removeTentacleHitRegions(displayId, reason);" in cleanup


def test_diagnostics_expose_the_server_sections():
    source = SOURCE.read_text(encoding="utf-8")
    diagnostics = _method(
        source,
        "private void handleStructuredTentacleDiagnosticsJson(CommandSender sender)",
    )
    assert 'record.put("hitRegionCount", (int) carriers.stream()' in diagnostics
    assert 'record.put("hitCarrierCount", carriers.size());' in diagnostics
    assert 'record.put("serverHitRegions",' in diagnostics


def test_one_swing_hitting_two_sections_applies_damage_once():
    source = SOURCE.read_text(encoding="utf-8")
    handler = _method(
        source,
        "public void onTentacleGuardianDamage(EntityDamageByEntityEvent event)",
    )
    dedup = handler.index("tentacleRegionHitTick.put(dedupKey, eventTickCounter)")
    apply = handler.index("applyTentacleGuardianDamage(")
    assert dedup < apply
    assert "previousTick == eventTickCounter" in handler
    assert "attacker.getUniqueId() + \"|\" + display.getUniqueId()" in handler
