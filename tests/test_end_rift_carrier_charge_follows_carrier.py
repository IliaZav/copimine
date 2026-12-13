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


def test_the_carrier_charge_is_bound_to_the_carrier_not_the_floor():
    # Players reported the charge lying flat on the arena floor instead of
    # hanging on the elite Enderman that carried it. A dropped Item with gravity
    # settles the moment the carrier moves on, so the drop must be weightless
    # and something must actively hold it on the mob.
    root = SRC.read_text(encoding='utf-8')
    spawn = method(root, 'private void spawnCurrentCarrierCharge(')

    assert 'value.setGravity(false)' in spawn, (
        'with gravity on the charge falls out of the carrier and lies in the arena'
    )
    assert 'value.setGravity(true)' not in spawn, (
        'gravity true would let the charge drop away from the carrier again'
    )

    tick = method(root, 'private void tickCurrentCarrierObjective(')
    assert "updateCurrentCarrierMarker(livingCarrier)" in tick
    assert "if (!isLiveOwnedEntity(currentCarrierState.carrier()))" in tick
    assert "spawnCurrentCarrierCharge(carrierChargeSpot)" not in tick
    marker = method(root, "private void updateCurrentCarrierMarker(")
    assert "carrier.getHeight() + .65D" in marker
    assert "distanceSquared(anchor) > .0625D" in marker
    assert "spawn(anchor, ItemDisplay.class" in marker
    assert "spawnCurrentCarrierCharge" not in marker
