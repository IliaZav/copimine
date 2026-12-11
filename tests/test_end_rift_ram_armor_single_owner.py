"""The client owns attached plates; each loose plate resolves an authored item and atlas."""
import json
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'tools/minecraft-26.3/client/src/main/resources/assets/copimineclient'
RUNTIME = ROOT / 'copimine-end-event/src/me/copimine/endevent/runtime/RiftRamEncounter.java'


def test_detached_geometry_uses_the_same_packaged_texture_as_attached_armor():
    atlas = ASSETS / 'textures/item/end_rift_ram_siege.png'
    assert atlas.read_bytes() == (ASSETS / 'textures/entity/end_rift_ram_siege.png').read_bytes()
    with Image.open(atlas) as texture:
        assert texture.size == (128, 128)
    for plate in ('pauldron', 'keel', 'greave', 'bracer'):
        name = f'ram_plate_{plate}'
        item = json.loads((ASSETS / f'items/{name}.json').read_text(encoding='utf-8'))
        assert item['model']['model'] == f'copimineclient:item/{name}'
        model = json.loads((ASSETS / f'models/item/{name}.json').read_text(encoding='utf-8'))
        assert model['textures']['plate'] == 'copimineclient:item/end_rift_ram_siege'
        faces = [face for element in model['elements'] for face in element['faces'].values()]
        assert faces and all(all(0 <= coordinate <= 16 for coordinate in face['uv']) for face in faces)


def test_one_attached_owner_even_with_an_unbound_viewer():
    server = RUNTIME.read_text(encoding='utf-8')
    assert 'serverArmorPanels' not in server and 'createArmor()' not in server
    # The plate is bound to its authored model through the legacy-safe
    # presentation shim. The shared CI classpath is the Java 21 Paper API,
    # which has no ItemMeta#setItemModel, so the direct 26.3-only call must
    # not come back into the runtime.
    assert 'me.copimine.endevent.presentation.ItemPresentationComponents.setItemModel(' in server
    assert 'new NamespacedKey("copimineclient", "ram_plate_" + socket.model())' in server
    assert 'setItemModel(new NamespacedKey(' not in server
    assert 'shedArmorPlate();' in server
    client = (ROOT / 'tools/minecraft-26.3/client/src/main/java/me/copimine/client/mixin'
              / 'RavagerEntityRendererMixin.java').read_text(encoding='utf-8')
    assert 'RiftRamArmorGeometry' in client
