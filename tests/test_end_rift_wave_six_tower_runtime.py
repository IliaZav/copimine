"""Wave 6 §6.4–§6.7: the main tower must be one building with four working levels.

The tower used to be a taller ordinary obelisk whose damage was a counter.  V7
turns it into a real encounter: four cannons on the deck, a construction yard
that raises real walls and turrets, a managed forge surface underneath, and a
single planner that alternates those attacks so the party never eats two
unavoidable mechanics at once.  These checks bind the runtime to
``WaveSixTowerPolicy`` instead of trusting prose in a report.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java'
SERVER = ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java'
POLICY = ROOT / 'copimine-end-event/src/me/copimine/endevent/domain/WaveSixTowerPolicy.java'
JOURNAL = ROOT / 'copimine-end-event/src/me/copimine/endevent/HazardMutationJournal.java'


def test_four_readable_levels_are_modelled_not_a_taller_obelisk():
    policy = POLICY.read_text(encoding='utf-8')
    assert 'enum Tier {' in policy and 'FORGE,' in policy
    assert 'CONSTRUCTION,' in policy and 'CANNON,' in policy and 'PLATFORM' in policy
    shape = RUNTIME.read_text(encoding='utf-8')
    assert 'WaveSixTowerPolicy.FORGE_TOP' in shape
    assert 'WaveSixTowerPolicy.CONSTRUCTION_TOP' in shape
    assert 'WaveSixTowerPolicy.CANNON_TOP' in shape
    assert 'WaveSixTowerPolicy.CANNON_MUZZLE_Y' in shape
    # The old finale was a fixed 13-layer silhouette; the new tower derives its
    # layer list from the tier ladder so a stage change is visible on the model.
    assert 'int expected = pillarShape().size();' in shape


def test_the_tower_planner_alternates_its_three_attacks():
    runtime = RUNTIME.read_text(encoding='utf-8')
    assert 'private int nextTowerActionTick, towerActionSlot;' in runtime
    assert 'towerActionSlot = (chosen + 1) % 3;' in runtime
    planner = runtime[runtime.index('private void tickTowerMechanisms('):
                      runtime.index('// --- cannon deck')]
    # Mutual exclusion with the Ram's own committed movement is not optional:
    # a charge the party cannot dodge plus a fresh cannon volley is unfair.
    assert 'action == Action.CHARGE' in planner
    assert 'action == Action.TRAMPLE' in planner
    assert 'WaveSixTowerPolicy.mayBuild(phase, structures.size())' in planner
    assert 'WaveSixTowerPolicy.cannonsActive(phase)' in planner
    assert 'WaveSixTowerPolicy.forgeActive(phase)' in planner
    assert 'forgeSurge(players, phase)' in planner


def test_the_cannon_deck_is_four_warned_single_volley_shots():
    runtime = RUNTIME.read_text(encoding='utf-8')
    assert 'WaveSixTowerPolicy.cannonOffsets()' in runtime
    assert 'WaveSixTowerPolicy.CANNON_WARNING_TICKS' in runtime
    assert 'WaveSixTowerPolicy.CANNON_FLIGHT_TICKS' in runtime
    # The core is a visible display that travels to a locked landing point.
    assert 'Location next = core.arc().at(' in runtime
    assert 'impactCannon(core.landing(), players)' in runtime
    # One accepted blast per victim per volley, from the actual landing point.
    assert 'cannonVictims.contains(player.getUniqueId())' in runtime
    blast = runtime[runtime.index('private void impactCannon('):
                    runtime.index('private void clearCannonVolley(')]
    assert 'host.damage(ram, player, WaveSixTowerPolicy.CANNON_DAMAGE)' in blast
    assert 'WaveSixTowerPolicy.CANNON_BLAST_RADIUS' in blast
    # A destroyed deck clears anything already charged, and cleanup does too.
    assert 'clearCannonVolley(true);' in runtime
    assert 'clearCannonVolley(false);' in runtime


def test_the_construction_yard_builds_real_blocks_through_the_host():
    runtime = RUNTIME.read_text(encoding='utf-8')
    # §6.5 forbids phantom walls: no BlockDisplay is used as a collider.
    yard = runtime[runtime.index('private boolean placeStructure(BuildRequest request)'):
                   runtime.index('private boolean finishStructure(')]
    assert 'host.placeStructure(cells, materials)' in yard
    assert 'BlockDisplay' not in yard
    assert 'WaveSixTowerPolicy.WALL_HEIGHT' in yard
    assert 'WaveSixTowerPolicy.TURRET_HEIGHT' in yard
    assert 'WaveSixTowerPolicy.TURRET_BASE' in yard
    # §6.5: the box that stops a charge is derived from the exact cells that
    # were journaled, not from a separately rounded tangent guess.
    finish = runtime[runtime.index('private boolean finishStructure('):
                     runtime.index('private void expireStructures(')]
    assert 'for (int[] cell : cells)' in finish
    assert '(maxX - minX + 1) / 2D' in finish
    assert '(minX + maxX + 1) / 2D' in finish
    # The blocks are announced first (crack/glow) and only then raised.
    assert 'pendingBuild = announceBuild(structureSerial);' in runtime
    assert 'WaveSixTowerPolicy.BUILD_WARNING_TICKS' in runtime
    assert 'renderBuildTelegraph(pendingBuild)' in runtime
    # The host owns a journal per structure and restores it on retire/crash.
    server = SERVER.read_text(encoding='utf-8')
    assert 'public int placeWaveSixStructure(' in server
    assert 'public boolean clearWaveSixStructure(' in server
    assert '"RIFT_STRUCTURE"' in server
    assert 'recoverWaveSixStructureJournals();' in server
    journal = JOURNAL.read_text(encoding='utf-8')
    assert 'isRiftStructureMutation()' in journal


def test_the_yard_respects_the_six_structure_cap_and_starts_at_five():
    runtime = RUNTIME.read_text(encoding='utf-8')
    assert 'WaveSixTowerPolicy.initialStructureBudget()' in runtime
    assert 'seedTowerDefences();' in runtime
    assert 'structures.size() >= WaveSixTowerPolicy.MAX_STRUCTURES' in runtime
    assert 'WaveSixTowerPolicy.mayBuild' in runtime
    # A wall expires on its policy lifetime; a turret stands until the tier dies.
    assert 'WaveSixTowerPolicy.wallLifetimeTicks(structure.slot)' in runtime
    assert 'if (!structure.wall) continue;' in runtime


def test_a_ram_into_a_wall_costs_no_progress_and_restores_the_wall():
    runtime = RUNTIME.read_text(encoding='utf-8')
    charge = runtime[runtime.index('private void charge(List<Player> players)'):
                     runtime.index('private void impact()')]
    # The wall test runs before the objective test and before movement.
    assert charge.index('shatterStructuresOnPath(from, to)') < charge.index('segmentHitsPillar(')
    shatter = runtime[runtime.index('private boolean shatterStructuresOnPath('):
                      runtime.index('private static double segmentEntryT(')]
    assert 'host.clearStructure(structure.batchId)' in shatter
    assert 'recover();' in shatter
    # No shield, release or impact credit may be spent by a wall.
    for forbidden in ('impacts++', 'swarmReleases.putIfAbsent', 'banked = true'):
        assert forbidden not in shatter
    # A wall behind the tower can never steal the pillar impact.
    assert 'if (pillarT >= 0D && pillarT <= 1D && entry > pillarT) continue;' in shatter


def test_the_forge_is_a_managed_surface_with_real_damage_and_overtime():
    runtime = RUNTIME.read_text(encoding='utf-8')
    assert 'private void refreshForgeSurface()' in runtime
    assert 'WaveSixTowerPolicy.FORGE_CHANNELS' in runtime
    assert 'WaveSixTowerPolicy.FORGE_BRANCHES' in runtime
    assert 'WaveSixTowerPolicy.onForgeSurface(' in runtime
    assert 'WaveSixTowerPolicy.forgeDamage(phase)' in runtime
    assert 'player.setFireTicks(' in runtime
    # The stage change re-seats the surface; the collapse removes it.
    assert 'refreshForgeSurface();' in runtime
    assert 'clearForgeSurface();' in runtime


def test_the_stage_ladder_is_driven_by_the_accepted_final_pillar_hits():
    runtime = RUNTIME.read_text(encoding='utf-8')
    crack = runtime[runtime.index('private void crackPillar()'):
                    runtime.index('private double standingPillarPlatformHeight()')]
    assert 'WaveSixTowerPolicy.phase(RiftRamPolicy.finalPillarStage(impacts))' in crack
    assert 'if (!WaveSixTowerPolicy.cannonsActive(phase)) clearCannonVolley(true);' in crack
    assert 'if (!WaveSixTowerPolicy.constructionActive(phase)) collapseStructures(true);' in crack
    # The surviving marksman is handed to gravity when the tower comes down.
    impact = runtime[runtime.index('private void impact()'):
                     runtime.index('private void crackPillar()')]
    assert 'dropPillarSkeleton();' in impact


def test_the_tower_inspection_is_diagnostic_only():
    runtime = RUNTIME.read_text(encoding='utf-8')
    debug = runtime[runtime.index('public boolean debugRaiseFinalTower('):
                    runtime.index('private boolean clearPillar()')]
    # It raises the real tower through the production path, it does not fake one.
    assert 'raisePillar()' in debug and 'crackPillar()' in debug
    assert 'impacts = RiftRamPolicy.MINOR_PILLARS;' in debug
    server = SERVER.read_text(encoding='utf-8')
    handler = server[server.index('private void handleTestRam('):
                     server.index('private boolean validTest(')]
    assert 'isOfficialAttemptActive()' in handler
    assert 'debugRaiseFinalTower(stage)' in handler
    for forbidden in ('award', 'reward', 'victoryStep =', 'phase = EventPhase'):
        assert forbidden not in handler
    # Reachable only from the permission-gated /cmend test group.
    assert 'if ("ram".equalsIgnoreCase(args[1]))' in server


def test_tower_mechanisms_are_ticked_only_while_the_final_tower_stands():
    runtime = RUNTIME.read_text(encoding='utf-8')
    standing = runtime[runtime.index('private boolean mainTowerStanding()'):
                       runtime.index('private WaveSixTowerPolicy.Phase towerPhase()')]
    assert 'pillar != null' in standing
    assert 'impacts < RiftRamPolicy.REQUIRED_IMPACTS' in standing
    assert 'RiftRamPolicy.isFinalPillar(RiftRamPolicy.pillarOrdinal(impacts))' in standing
    advance = runtime[runtime.index('private void advance()'):
                      runtime.index('private void chargeTell(')]
    assert 'tickTowerMechanisms(players);' in advance
