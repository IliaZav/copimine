"""Wave 6 runtime: the Rift Ram replaces the completed-by-triangle ritual.

The wave never completed because currentObjectiveProgressComplete() asked for
wave6Complete AND RitualCasterProgressionPolicy.mayComplete(mage deaths,
prisoner, prison broken, sphere clean) at the same instant. These checks read the
monolith and assert the new contract: a single ram, a banked charge guard before
any effect, and completion that depends on nothing from the deleted encounter.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java"


def body(start: str, end: str) -> str:
    text = SOURCE.read_text(encoding="utf-8")
    return text[text.index(start):text.index(end, text.index(start))]


def test_wave_six_completion_no_longer_consults_the_deleted_encounter():
    text = SOURCE.read_text(encoding="utf-8")
    start = text.index("private boolean currentObjectiveProgressComplete(")
    block = text[start:text.index("private String carrierDiagnosticText(", start)]
    wave6 = block[block.index("case RIFT_RAM"):block.index("case REALITY_SPLIT")]
    # The branch must be EXACTLY the ram condition. A substring check passes even
    # when another term is ANDed in later, which is how the legacy flags could
    # creep back -- so normalise whitespace and compare the whole expression.
    branch = " ".join(wave6[len("case RIFT_RAM -> "):].split())
    assert branch == "riftRam != null && riftRam.complete();", branch
    for legacy in ("ritualCasterDeathCount", "wave6PrisonBroken",
                   "isRitualSphereRuntimeClean", "RitualCasterProgressionPolicy"):
        assert legacy not in wave6, (
            f"{legacy} belongs to the deleted encounter and must not gate completion")


def test_the_ritual_objective_can_never_report_completion():
    text = SOURCE.read_text(encoding="utf-8")
    start = text.index("private boolean currentObjectiveProgressComplete(")
    block = text[start:text.index("private String carrierDiagnosticText(", start)]
    assert "case COLLAPSE_RINGS, RITUAL_SPHERE -> false;" in block, (
        "a legacy objective must stay inert, so an old snapshot cannot look complete")


RUNTIME = ROOT / "copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java"


def runtime_body(start, end):
    text = RUNTIME.read_text(encoding="utf-8")
    return text[text.index(start):text.index(end, text.index(start))]


def test_the_impacts_are_banked_before_any_effect_runs():
    impact = runtime_body("private void impact()", "private void trample(")
    assert impact.index("banked=true; impacts++;") < impact.index("clearPillar()")


def test_one_ram_is_the_whole_spawn_guard():
    spawn = runtime_body("public void start(", "private Location findSite(")
    assert "if (ram != null || closed)" in spawn
    assert spawn.count("spawn(site, Ravager.class") == 1


def test_the_wave_schedule_is_empty_so_nothing_else_spawns():
    text = SOURCE.read_text(encoding="utf-8")
    start = text.index("} else if (wave == 6) {")
    block = text[start:text.index("} else if (wave == 7) {", start)]
    assert "waveSpawnSchedule = List.of();" in block, (
        "a scheduled roster would re-introduce the uncontrolled spawns the ram replaces")
    assert "startRiftRam(world, core);" in block


def test_scale_drives_the_hitbox_not_only_the_modelsheet():
    spawn = runtime_body("public void start(", "private Location findSite(")
    assert "Attribute.GENERIC_SCALE" in spawn
    # W6-01 asked for a visibly bigger Ram. The authoritative constant is
    # BOSS_SCALE (1.7); scale must be driven by the policy, never inlined, so the
    # hitbox, the client model and the armour offsets cannot drift apart.
    assert "RiftRamPolicy.BOSS_SCALE" in spawn


def test_the_charge_locks_its_direction_and_never_homes():
    charge = runtime_body("private void charge(", "private void impact()")
    assert "direction.clone()" in charge and "getTarget()" not in charge


def test_the_charge_uses_swept_pillar_collision():
    charge = runtime_body("private void charge(", "private void impact()")
    first = runtime_body("private ChargeContact firstChargeContact(", "private double pillarChargeEntry(")
    pillar = runtime_body("private double pillarChargeEntry(", "private static double chargeEntry(")
    assert "firstChargeContact(from, to, body)" in charge
    assert "pillarChargeEntry(from, to, body)" in first
    assert "pillarColliderHalfWidth(impacts)" in pillar and "chargeEntry(from, to, body," in pillar
    assert "host.core()" not in charge and "segmentHitsCore" not in charge


def test_armour_fragments_are_temporary_and_lootless():
    text = RUNTIME.read_text(encoding="utf-8")
    assert "entity.setPersistent(false);" in text
    assert "dropItem" not in text and "FallingBlock" not in text
    # Stone shards expire at 30 ticks; a torn plate is presentation too, so it
    # lives exactly as long as the policy allows and is removed, never dropped.
    assert "int lifetime=d.plate()?RiftRamPolicy.PLATE_DEBRIS_LIFETIME_TICKS:30;" in text
    assert "if (age >= lifetime || !d.display().isValid()) { host.remove(d.display());" in text


def test_the_core_is_untouched_when_the_ram_finishes():
    complete = runtime_body("public void died(", "private boolean clearPillar()")
    # The Ram and its pillars must both be defeated; V7 also holds completion
    # while admitted swarms are still pending, so the formula may carry extra
    # durable-owner terms after the two required ones.
    assert "completed = ramDefeated && pillarSkeletonDefeated" in complete
    assert "if (completed) cleanupDisplays();" in complete
    assert "getBlock().set" not in RUNTIME.read_text(encoding="utf-8")


def test_the_pillar_collider_is_real_solid_and_host_journaled():
    # The encounter still never writes terrain itself (asserted above). A pillar
    # is nevertheless solid: the host owns a journaled barrier volume whose
    # footprint and height come from the policy, so hiding behind the pillar and
    # the Ram reaching the pillar are true in the world, not only in the model.
    text = RUNTIME.read_text(encoding="utf-8")
    assert "host.placePillarCollider(" in text
    assert "RiftRamPolicy.pillarColliderHalfWidth(impacts)" in text
    assert "RiftRamPolicy.pillarColliderHeight(impacts)" in text
    assert "host.clearPillarCollider()" in text
    assert "getBlock().set" not in text, (
        "the encounter must keep terrain ownership with the host, never the journal")

    # A crack shrinks the visible pillar, so the barrier has to follow it: a
    # model that lost a section must not leave its original full-height wall.
    crack = runtime_body("private void crackPillar()",
                         "private double standingPillarPlatformHeight()")
    assert "host.placePillarCollider(" in crack
    assert "RiftRamPolicy.pillarColliderHalfWidth(impacts)" in crack
    assert "RiftRamPolicy.pillarColliderHeight(impacts)" in crack
    # A refused rebuild is a presentation degradation, never a reason to abort
    # the encounter: the host journals the refusal, and the crack keeps the
    # remaining barrier (or none) instead of throwing the wave away.
    assert "damaged-pillar-collider-refused" not in crack
    assert "END_RIFT_RAM_PILLAR_COLLIDER_REFUSED" in SOURCE.read_text(encoding="utf-8")
    # ...and the model, the platform and the collider read one policy geometry.
    assert "RiftRamPolicy.pillarSilhouetteHeight(impacts)" in text
    assert "7.4" not in text, (
        "the pillar geometry must live in RiftRamPolicy, not be re-typed here")

    host = SOURCE.read_text(encoding="utf-8")
    assert "private boolean placeRiftRamPillarCollider(" in host
    assert "private boolean clearRiftRamPillarCollider(" in host
    assert "\"RIFT_PILLAR\"" in host
    assert "entry.isRiftPillarMutation()" in host, (
        "boot recovery must restore a pillar collider left by a crash")
    assert "hazardJournal.prepare(" in host
    assert "hazardJournal.markApplied()" in host
    assert "hazardJournal.markRestored()" in host


def test_cold_boot_restore_loads_owned_pillar_chunks_before_restoring():
    # After a restart no arena chunk is loaded. The RIFT_PILLAR restore treats
    # an unloaded cell as unconfirmed and aborts the whole journal, which leaves
    # it APPLIED forever (blocking every later hazard prepare) and forces
    # RECOVERY_REQUIRED even though no barrier survives. Recovery must therefore
    # load exactly the owned pillar chunks before it starts matching cells.
    text = SOURCE.read_text(encoding="utf-8")
    start = text.index("private void recoverHazardJournal()")
    recovery = text[start:text.index("private void applySnapshot(", start)]
    load = recovery.index("world.getChunkAt(entry.x() >> 4, entry.z() >> 4)")
    assert load < recovery.index("int restored = 0;"), (
        "the owned pillar chunks must be loaded before the restore loop")
    assert "entry.isRiftPillarMutation()" in recovery[:load]
    assert "WAVE_HAZARD_RECOVERY_CHUNK_LOAD_FAILED" in recovery


def test_the_charge_checks_real_ground_up_to_the_first_impact():
    charge = runtime_body("private void charge(", "private void impact()")
    assert charge.index("firstChargeContact(") < charge.index("walkLineOpen(from, travelled")
    assert charge.index("walkLineOpen(from, travelled") < charge.index("impact();")
