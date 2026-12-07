"""A09 / V7-87: exactly one visible owner of the Ram's bolted armour.

The encounter builds seven ``NETHERITE_BLOCK`` display panels on the Ram, and
the client also renders seven authored plates bound to the same armour stage.
Both used the same section ids, so every plate was drawn twice -- a hard, boxy
Netherite cube and a textured plate -- and reading the art was impossible.

The authored plates own the bolted armour. The server keeps its collider-sized
panels only as a fallback for a client that cannot show the signed plate
texture (an unbound or older visual), so the Ram is never unarmoured and never
double-armoured. These probes pin both halves of that contract.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNTIME = ROOT / 'copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java'
EVENT = ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java'
MIXIN = ROOT / 'tools/minecraft-26.3/client/src/main/java/me/copimine/client/mixin/RiftRamModelAnimationMixin.java'


def body(text: str, signature: str) -> str:
    start = text.index(signature)
    open_at = text.index('{', start)
    depth = 0
    for index in range(open_at, len(text)):
        if text[index] == '{':
            depth += 1
        elif text[index] == '}':
            depth -= 1
            if depth == 0:
                return text[open_at:index + 1]
    raise AssertionError('unterminated: ' + signature)


def leading_comment(text: str, signature: str) -> str:
    """The javadoc that documents a method (it precedes the signature)."""
    start = text.index(signature)
    end = text.rindex('*/', 0, start)
    open_at = text.rindex('/**', 0, end)
    return text[open_at:end + 2]


def runtime() -> str:
    return RUNTIME.read_text(encoding='utf-8')


def test_the_server_panels_are_a_fallback_not_a_second_owner():
    doc = leading_comment(runtime(), 'private void createArmor(')
    lowered = doc.lower()
    assert 'authored client plates' in lowered, (
        'the server must state that the client plates own the bolted armour')
    assert 'fallback' in lowered, (
        'the server needs the reader to know its panels are the fallback path')
    assert 'serverArmorPanels' in runtime(), (
        'the fallback decision must be an explicit switch, not an accident')


def test_the_fallback_is_hidden_until_a_viewer_needs_it():
    create = body(runtime(), 'private void createArmor(')
    # createArmor only bolts the sections; addArmor decides visibility.
    assert 'addArmor(' in create
    add = body(runtime(), 'private void addArmor(')
    assert 'if (!serverArmorPanels)' in add and 'new Vector3f(), new Quaternionf()' in add, (
        'a fresh panel must start hidden (zero scale) while the client draws the '
        'authored plate, or the player sees two stacked sets of armour')
    # The throw collider is a separate experiment: panels always exist.
    assert 'if (section <= impacts) return;' in add


def test_flipping_the_owner_acts_on_live_panels():
    text = runtime()
    setter = body(text, 'public void setServerArmorPanels(boolean fallback)')
    assert 'piece.display().setTransformation(' in setter, (
        'flipping the switch has to act on panels that already exist, not only '
        'on the next section that refreshes')
    assert 'fallback ? piece.size() : new Vector3f()' in setter, (
        'showing the fallback restores the authored plate size, hiding it takes '
        'the panel out of renders')
    assert 'serverArmorPanels = fallback;' in setter
    # The switch never gates the collider.
    assert 'computeThrowBox' not in setter and 'collider' not in setter.lower()


def test_the_shed_shard_is_not_part_of_the_bolted_armour():
    text = runtime()
    # A shed piece is a separate effect: it must never be hidden with the panels.
    shard = text[text.index('BlockDisplay shard = block(start, Material.NETHERITE_BLOCK'):]
    assert 'serverArmorPanels' not in shard[:600]


def test_the_host_switches_owner_on_signed_evidence_not_on_a_guess():
    event = EVENT.read_text(encoding='utf-8')
    assert 'riftRam.setServerArmorPanels(' in event, (
        'the host owns the decision; the encounter cannot know about bindings')
    gate = body(event, 'boolean viewersDrawAuthoredPlates(')
    assert 'clientBindingReadyPlayers' in gate and 'endEventBridgeV4' in gate, (
        'only a bound client that reports the signed visual as applied proves '
        'it can draw the authored plates')


def test_the_client_clears_its_plates_only_when_it_cannot_draw_them():
    mixin = MIXIN.read_text(encoding='utf-8')
    pose = body(mixin, 'private void copimine$ramPose(')
    assert 'RiftRamArmorGeometry.applyStage(root, stage);' in pose
    refusal = pose[:pose.index('RiftRamArmorGeometry.applyStage(root, stage);')]
    assert 'applyStage(root, -1)' in refusal, (
        'an unbound Ram or a missing signed texture must clear all plates so '
        'the server fallback is what the player actually sees')


def test_the_armour_stage_is_shared_so_both_sides_agree():
    client_policy = (ROOT / 'tools/minecraft-26.3/client/src/main/java/me/copimine/client/'
                     'RiftRamVisualPolicy.java').read_text(encoding='utf-8')
    assert 'stageForVisual' in client_policy
    assert 'visualForArmorStage' in client_policy
    assert 'END_RIFT_RAM_ARMOR" + riftRam.impacts()' in EVENT.read_text(encoding='utf-8'), (
        'one stage counter, shared by the server id and the client policy')
