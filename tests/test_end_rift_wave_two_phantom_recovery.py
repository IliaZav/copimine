from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'copimine-end-event' / 'src' / 'me' / 'copimine' / 'endevent' / 'CopiMineEndEvent.java'


def method(root: str, signature: str) -> str:
    start = root.index(signature)
    depth = 0
    for index in range(start, len(root)):
        if root[index] == '{':
            depth += 1
        elif root[index] == '}':
            depth -= 1
            if depth == 0:
                return root[start:index + 1]
    raise AssertionError('unbalanced body for ' + signature)


def spawn_block(root: str) -> str:
    # Only the opening cinematic reserves a phantom slot. Reinforcements are
    # released as a full counted group on the roster-clear tick, so the
    # reservation below has to stay fenced to the activation that owns it.
    start = root.index('Location reservedPhantomSpawn = null;\n        if (waveSpawnWave == 2 && group.endermen() > 0)')
    return root[start:start + 2600]


def test_a_phantom_slot_is_only_reserved_by_its_own_fenced_activation():
    # The reservation is what turns a counted Endermen body into a materialised
    # phantom. A state left over from another group, wave, event or generation
    # must never be adopted: that would hand the next subwave a phantom that was
    # never authored for it.
    root = SRC.read_text(encoding='utf-8')
    block = spawn_block(root)

    assert 'activation.fence().equals(fence)' in block, (
        'the reservation must be fenced to this event, generation and group'
    )
    assert 'activation.phase() == WaveTwoPhantomMaterializationPolicy.Phase.TARGETABLE' in block, (
        'only a materialised, targetable actor can be adopted'
    )
    assert 'waveTwoPhantomActivationGroup == groupNumber' in block, (
        'another group\'s activation must not leak into this one'
    )
    assert 'waveTwoPhantomActivationLocation != null' in block, (
        'a reservation without a location cannot place the body'
    )
    assert 'reservedPhantomSpawn = waveTwoPhantomActivationLocation.clone()' in block, (
        'the adopted point must be a clone so later mutation cannot retarget it'
    )
    spawn = method(root, 'private boolean spawnNextWaveGroup(')
    assert 'waveTwoPhantomActivationState = null' in spawn, (
        'the consumed activation has to be retired whole, or a lingering '
        'TARGETABLE refuses every later Endermen subwave'
    )


def test_the_pending_activation_is_retried_from_the_hunt_tick():
    root = SRC.read_text(encoding='utf-8')
    tick = method(root, 'private void tickCurrentHuntObjective(')

    assert 'retryPendingWaveTwoPhantomActivation(now)' in tick, (
        'something has to drain the debt; the spawn path runs only once per subwave'
    )
    # The mark update must run first: the retry needs the mark to exist.
    assert tick.index('updateMarkedTargetObjective(now)') < tick.index(
        'retryPendingWaveTwoPhantomActivation(now)'), (
        'marks are what a phantom layout is built from, so they come first'
    )


def test_the_retry_cannot_outlive_its_wave():
    root = SRC.read_text(encoding='utf-8')
    retry = method(root, 'private void retryPendingWaveTwoPhantomActivation(')

    assert 'activeWave != 2 || phase != EventPhase.WAVE_2' in retry, (
        'a pending group id from wave 2 must never fire during a later wave'
    )
    assert 'waveTwoPhantomActivationPendingGroup = 0' in retry, (
        'leaving wave 2 has to clear the debt'
    )
    assert 'waveTwoPhantomRetryAtMillis' in retry, (
        'an unbounded retry would call the layout engine every single tick'
    )
    assert 'waveTwoMarkedParticipants.isEmpty()' in retry, (
        'with nobody marked no layout can exist, so the debt has to survive'
    )
    assert 'pendingGroup > waveSpawnSchedule.size()' in retry, (
        'a group id past the schedule is stale and must not index the list'
    )


def test_the_retry_does_not_double_start_an_activation():
    root = SRC.read_text(encoding='utf-8')
    retry = method(root, 'private void retryPendingWaveTwoPhantomActivation(')

    assert 'waveTwoPhantomWarningTask != null' in retry, (
        'a warning already scheduled owns the activation'
    )
    assert 'Phase.WARNING' in retry and 'Phase.TARGETABLE' in retry, (
        'both in-flight phases must block a second start'
    )
    assert retry.index('waveTwoPhantomWarningTask != null') < retry.index(
        'tryBeginWaveTwoPhantomActivation('), (
        'the in-flight guard has to run before the attempt'
    )


def test_a_recovered_activation_clears_the_debt():
    root = SRC.read_text(encoding='utf-8')
    retry = method(root, 'private void retryPendingWaveTwoPhantomActivation(')
    tail = retry[retry.index('tryBeginWaveTwoPhantomActivation('):]

    assert 'waveTwoPhantomActivationPendingGroup = 0' in tail, (
        'a successful retry must not keep retrying forever'
    )
    assert 'WAVE_TWO_PHANTOM_ACTIVATION_RECOVERED' in tail, (
        'the recovery has to be visible in the log to be diagnosable'
    )


def test_deferred_phantom_retry_is_fenced_bounded_and_reachable_on_opening_group():
    root = SRC.read_text(encoding='utf-8')
    tick = method(root, 'private void tickCurrentHuntObjective(')
    defer = method(root, 'private void deferWaveTwoPhantomActivation(')
    retry = method(root, 'private void retryPendingWaveTwoPhantomActivation(')
    group = method(root, 'private void spawnWaveGroup(World world, Location core, int wave, boolean guardianWave, boolean test,\n                                WaveMechanicsPolicy.WaveCounts group, int baseIndex,\n                                Location reservedPhantomSpawn)')

    assert 'if (waveTwoPhantomActivationPendingGroup == 1)' in tick, (
        'opening-group phantom deferral must be retried instead of bypassed by spawnNextWaveGroup'
    )
    assert 'generation != fence.generation()' in defer and 'fence.groupNumber()' in defer, (
        'deferral must reject stale generation or group callbacks'
    )
    assert 'MAX_WAVE_TWO_PHANTOM_RETRIES' in defer and 'MAX_WAVE_TWO_PHANTOM_RETRIES' in retry, (
        'phantom retries must have an explicit upper bound'
    )
    assert 'isLiveOwnedEntity(enderman.getUniqueId())' in group, (
        'reserved phantom cell spawn must verify entity survival before spawning remaining mobs'
    )
