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


def test_a_warned_volley_fires_even_when_its_release_tick_was_skipped():
    runtime = RUNTIME.read_text(encoding='utf-8')
    volley = runtime[runtime.index('private void tickCannonVolley('):
                     runtime.index('/** A visible, short muzzle kick')]
    # The Ram's forge rescue returns before the tower ticks for up to 48 ticks,
    # so the exact release tick can be skipped while the waggle is armed. The
    # telegraphed shot must still land once instead of vanishing.
    assert 'WaveSixTowerPolicy.cannonReleaseDue(age, !cannonWarnings.isEmpty())' in volley
    assert 'cannonVolleyStarted = tick - CANNON_WARNING_TICKS;' in volley
    # Restarting the flight clock keeps the core visibly in the air, and the
    # cleared waggle cannot fire a second, duplicate release.
    release = volley.index('WaveSixTowerPolicy.cannonReleaseDue(')
    assert volley.index('cannonWarnings.clear();') > release
    assert 'cannonVolleyStarted = -1;' in volley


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
    # §6.5: each collidable cell belongs to the exact journaled structure.
    finish = runtime[runtime.index('private boolean finishStructure('):
                     runtime.index('private void expireStructures(')]
    assert 'for (int[] cell : cells)' in finish
    assert 'new Construction(batchId, centre, cells,' in finish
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
    assert 'WaveSixTowerPolicy.mayBuild(phase, structures.size())' in runtime
    # A wall expires on its policy lifetime; a turret stands until the tier dies.
    assert 'WaveSixTowerPolicy.wallLifetimeTicks(structure.slot)' in runtime
    assert 'if (!structure.wall) continue;' in runtime


def test_a_ram_into_a_wall_costs_no_progress_and_restores_the_wall():
    runtime = RUNTIME.read_text(encoding='utf-8')
    charge = runtime[runtime.index('private void charge(List<Player> players)'):
                     runtime.index('private void impact()')]
    assert charge.index('firstChargeContact(from, to, body)') < charge.index('walkLineOpen(')
    assert charge.index('walkLineOpen(') < charge.index('retireStructure(obstacle)')
    collision = runtime[runtime.index('private ChargeContact firstChargeContact('):
                        runtime.index('private double pillarChargeEntry(')]
    shatter = charge[charge.index('if (obstacle != null)'):charge.index('else if (!banked')]
    assert 'retireStructure(obstacle)' in shatter
    assert 'begin(Action.BARRIER_HIT);' in shatter
    # No shield, release or impact credit may be spent by a wall.
    for forbidden in ('impacts++', 'swarmReleases.putIfAbsent', 'banked = true'):
        assert forbidden not in shatter
    # A wall behind the tower can never steal the pillar impact.
    assert 'for (int[] cell : structure.cells)' in collision
    assert 'new ChargeContact(pillarEntry, null)' in collision
    assert 'entry >= 0D && (closest == null || entry < closest.entry())' in collision


def test_forge_applies_and_restores_columns_before_releasing_progress():
    server = SERVER.read_text(encoding='utf-8')
    prepare = server[server.index('private int placeWaveSixBlocks('):
                     server.index('private RiftRamEncounter.ForgeProgress advanceWaveSixForge(')]
    assert 'WaveSixForgePolicy.ownsFloorDepth(trenchFloor, y)' in prepare
    assert 'isArenaLocation(surface)' in prepare
    assert 'stableForgeFoundation(world, x, y - 1, z)' in prepare
    assert prepare.index('journal.prepare(') < prepare.index('waveSixForgeCarves.put(')
    apply = server[server.index('private RiftRamEncounter.ForgeProgress advanceWaveSixForge('):
                   server.index('private RiftRamEncounter.ForgeProgress coolWaveSixForge(')]
    restore = server[server.index('private RiftRamEncounter.ForgeProgress coolWaveSixForge('):
                     server.index('public boolean clearWaveSixStructure(')]
    for method in (apply, restore):
        assert 'WAVE_SIX_FORGE_BLOCKS_PER_TICK' in method
        assert 'world.getNearbyEntities(' in method
    assert apply.index('stableForgeFoundation(world, first.x(), bottom - 1, first.z())') < apply.index('block.setBlockData(')
    assert apply.index('cell.floorOriginal().equals(') < apply.index('block.setBlockData(')
    assert restore.index('live.equals(cell.webOriginal())') < restore.index('restoreBlock(')
    assert restore.index('cooling.columns.isEmpty()') < restore.index('journal().markRestored()')
    runtime = RUNTIME.read_text(encoding='utf-8')
    assert 'activeSwarm.isEmpty() && forgeBatchId < 0' in runtime


def test_the_forge_is_a_real_journaled_lava_network():
    runtime = RUNTIME.read_text(encoding='utf-8')
    policy = (ROOT / 'copimine-end-event/src/me/copimine/endevent/domain/WaveSixForgePolicy.java')
    forge = policy.read_text(encoding='utf-8')
    # §6.6 asks for a network with a real depth budget, long channels, branches
    # and dry bridges, not a painted ring of magma displays.
    assert 'public record Cell(int dx, int dz, int depth, Kind kind)' in forge
    assert 'CHANNEL_START' in forge and 'MAX_DEPTH = 2' in forge
    assert 'BRIDGE_HALF_ALONG' in forge and 'bridgeRects()' in forge
    assert 'ForgeCell' not in runtime
    assert 'WaveSixForgePolicy.cells(phase)' in runtime
    # The host writes real lava blocks through the same durable journal the
    # walls use, and a player standing on a cell is skipped, not buried.
    assert 'host.placeForgeTerrain(cells, materials)' in runtime
    assert 'host.clearForgeTerrain(forgeBatchId)' in runtime
    assert 'Material.LAVA.createBlockData().getAsString()' in runtime
    # §6.6: the rim is excavated (air) and the lava sits on the trench bottom;
    # old builds placed lava flush with the walking surface, which read as a
    # painted puddle instead of a real trench.
    assert 'String air = Material.AIR.createBlockData().getAsString()' in runtime
    assert 'materials.add(air)' in runtime
    assert 'materials.add(lava)' in runtime
    assert 'int bottom = floor - cell.depth()' in runtime
    # A real two-block trench traps a ground walker. The Ram is invulnerable, so
    # this is a progression stall, not damage: it is nudged back to the dry disc
    # inside CHANNEL_START instead of standing in its own lava.
    assert 'private boolean rescueRamFromForge()' in runtime
    assert runtime.index('if (rescueRamFromForge())') < runtime.index('fail("ravager-outside-arena")')
    assert 'isCarvedForgeColumn(at, forgeInstalledPhase)' in runtime
    assert 'world.getBlockAt(x, y - depth, z).getType() == Material.LAVA' in runtime
    assert 'rescueRamFromForge();' in runtime
    assert 'WaveSixForgePolicy.burns(' in runtime
    assert 'WaveSixForgePolicy.CARVE_WARNING_TICKS' in runtime
    assert 'announceForgeCarve(phase)' in runtime
    assert 'private boolean forgeLive()' in runtime
    assert 'pending' in runtime and 'forgeLive()' in runtime
    # The announced phase is not the installed one: burns only run on the phase
    # whose blocks the host confirmed, and only over cells that are really
    # carved (a refused or body-occupied cell stays dry).
    assert 'forgeInstalledPhase' in runtime
    assert 'burnsInstalledRelief(' in runtime
    assert 'WaveSixTowerPolicy.forgeDamage(live)' in runtime
    # A failed restore keeps the batch owned and retries instead of leaking
    # lava until the next server restart.
    assert 'retryPendingForgeRestore()' in runtime
    assert 'forgeRestorePending' in runtime
    assert 'player.setFireTicks(' in runtime
    # The stage change re-seats the relief; the collapse removes it and the burn
    # pulse only runs while the journaled lava is actually present.
    assert 'refreshForgeTerrain();' in runtime
    assert 'clearForgeTerrain();' in runtime
    assert 'if (!forgeLive() || live == null || !WaveSixTowerPolicy.forgeActive(live)' in runtime
    server = SERVER.read_text(encoding='utf-8')
    assert 'public int placeWaveSixForge(' in server
    assert '"RIFT_FORGE"' in server
    assert 'placeWaveSixBlocks(ownerEvent, ownerGeneration, cells, materials, true)' in server
    assert 'boolean terrain' in server
    # A body's guard box reaches one block down so the support under a standing
    # player is never carved away.
    assert 'box.getMinY() - 1.2D' in server
    journal = JOURNAL.read_text(encoding='utf-8')
    assert 'isRiftForgeMutation()' in journal
    assert 'RIFT_FORGE' in journal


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
