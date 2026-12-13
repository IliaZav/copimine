"""Wave 6 §2.4/§6: the siege must open with a staged, bounded awakening.

The wave used to spawn the Ravager, its armour and the first tower on the same
tick the wave started, so the party never saw the siege arrive. The opening is
now a four-second, three-beat scene: ground rumble, the first tower rising, then
the Ram and its armour. It must stay fair (nothing can be hit), bounded, and
crash-safe (a restart during the opening replays it rather than rehydrating a
half-built wave).
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java'


def source():
    return RUNTIME.read_text(encoding='utf-8')


def test_the_action_machine_has_a_dedicated_awakening_state():
    text = source()
    assert 'private enum Action { AWAKENING, CHASE,' in text
    assert 'case AWAKENING -> { /* staged opening is handled before the Ram guards */ }' in text


def test_start_reserves_the_site_and_enters_the_opening_instead_of_spawning():
    text = source()
    body = text[text.index('public void start(int players) {'):
                text.index('private void tickAwakening(')]
    assert 'findSite(0, null)' in body
    assert 'begin(Action.AWAKENING)' in body
    # The Ram body is only created by the staged spawn helper, never in start().
    assert '.spawn(site, Ravager.class' not in body
    assert 'spawnRam(awakenSite)' in text


def test_the_opening_is_bounded_and_moves_the_tower_then_the_ram():
    text = source()
    assert 'AWAKENING_MAX_TICKS = 100' in text
    assert 'AWAKENING_PILLAR_TICK = 30' in text
    assert 'AWAKENING_RAM_TICK = 60' in text
    body = text[text.index('private void tickAwakening('):
                 text.index('/** Spawns the one official Ravager on the reserved site')]
    # Hard cap instead of an unbounded wait.
    assert 'fail("awakening-exceeded-bound:"' in body
    # Beat 2 raises the first tower through the same validated builder, and the
    # tower site is admitted at least six blocks away from the Ram's ground.
    assert 'findSite(impacts, awakenSite)' in body
    assert 'buildPillar()' in body
    # Beat 3 introduces the body and publishes its authoritative armor stage.
    assert 'spawnRam(awakenSite)' in body
    assert 'host.visualsChanged();' in body
    assert body.index('if (!pillarSiteSafe(awakenSite, 0))') < body.index('spawnRam(awakenSite)')
    assert 'findSite(0, pillar)' in body
    assert 'nextRamEmergenceAge = age + 10;' in body
    assert 'nextCannonTick = Math.max(nextCannonTick, tick + 35);' in body
    assert body.index('begin(Action.CHASE)') < body.index('host.checkpoint()')


def test_the_ram_bar_is_not_published_before_the_body_exists():
    text = source()
    assert 'public boolean awakening() { return action == Action.AWAKENING; }' in text
    monolith = (ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java').read_text(
        encoding='utf-8')
    bar = monolith[monolith.index('private void updateRiftRamBossBar()'):
                   monolith.index('One authored bar per live Wave 7 miniboss')]
    assert 'if (riftRam.awakening()) {' in bar
    awakening = bar[bar.index('if (riftRam.awakening()) {'):]
    assert 'setVisible(false);' in awakening[:awakening.index('}') + 1]
    assert 'return;' in awakening[:awakening.index('}') + 1]


def test_no_attack_can_fire_before_the_ram_is_awake():
    text = source()
    advance = text[text.index('private void advance() {'):
                   text.index('private void begin(Action next)')]
    awakening = advance[advance.index('if (action == Action.AWAKENING)'):
                        advance.index('if (ram==null || !ram.isValid()')]
    # The staged branch returns before the Ram guards, the tower planner, the
    # marksman and the health floor; there is no path from it into an attack.
    assert 'tickAwakening(players);' in awakening
    assert 'return;' in awakening
    assert 'tickTowerMechanisms' not in awakening
    assert 'tickPillarSkeleton' not in awakening
    assert 'enforceHealthFloor' not in awakening


def test_a_running_awakening_counts_as_a_live_wave():
    text = source()
    body = text[text.index('public boolean ready()'):text.index('/** Live body health')]
    assert 'action == Action.AWAKENING' in body


def test_each_beat_leaves_a_server_log_receipt():
    text = source()
    for token in ('RIFT_RAM_AWAKENING beat=1 site=', 'RIFT_RAM_AWAKENING beat=2 tower=',
                  'RIFT_RAM_AWAKENING beat=3 ram='):
        assert token in text, f"missing native evidence log: {token}"


def test_snapshot_and_restore_replay_an_unfinished_opening():
    text = source()
    assert 'data.put("ram.awakening",Boolean.toString(action==Action.AWAKENING));' in text
    restore = text[text.index('public void restore(Map<String,String> data)'):
                   text.index('public static boolean isPersistedSwarm')]
    assert '"true".equals(data.get("ram.awakening"))' in restore
    branch = restore[restore.index('"true".equals(data.get("ram.awakening"))'):
                     restore.index('RiftRamRecoveryPolicy.Actors actors')]
    assert 'action=Action.AWAKENING;' in branch
    assert 'awakenBeat=1;' in branch
    # A replayed opening must not require a Ravager that never existed.
    assert 'missing-persistent-ravager' not in branch


def test_a_replayed_opening_reacquires_the_reserved_ground():
    text = source()
    body = text[text.index('private void tickAwakening('):
                text.index('/** Spawns the one official Ravager on the reserved site')]
    # The restore branch clears awakenSite; the first tower beat must find it
    # again, otherwise beat 3 would call spawnRam(null).
    assert 'if (awakenSite == null) awakenSite = findSite(0, null);' in body
    assert 'findSite(impacts, awakenSite)' in body
    assert 'if (awakenSite == null) { fail("no-safe-ravager-site"); return; }' in body
    # spawnRam is never reached with a null site.
    assert body.index('if (awakenSite == null) { fail("no-safe-ravager-site"); return; }') \
        < body.index('spawnRam(awakenSite)')


def test_display_ticking_is_null_safe_before_the_ram_exists():
    text = source()
    update = text[text.index('private void updateDisplays() {'):
                  text.index('private boolean hasPendingSwarms() {')]
    # Beat 2 animates a raised tower while the client rig has no Ravager yet.
    displays = update[:update.index('private void updateDebris()')]
    assert 'ram.getLocation()' not in displays
    # The tower emergence animation keeps running during the opening.
    assert 'pillarSettlePending' in update


def test_siege_effects_are_safe_before_ram_materialises():
    from pathlib import Path
    source = (Path(__file__).resolve().parents[1] /
              "copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java").read_text("utf8")
    accent = source.split("private void siegeAccent() {", 1)[1].split("}", 1)[0]
    assert accent.strip().startswith("if (ram == null || !ram.isValid() || ram.isDead()")
    assert accent.index("return;") < accent.index("ram.getLocation()")
