import json
import struct
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
ASSETS = "assets/copimineclient/"
CLIENT = ROOT / "thirdparty/client-mods/CopiMineClient-0.1.5+26.3.jar"


def test_shipped_sculptures_and_animated_atlas():
    with ZipFile(CLIENT) as jar:
        models = set()
        for part in ("rift_gate", "portal_inner", "portal_shard", "rift_fireball",
                     "rift_obelisk_full", "rift_obelisk_damaged", "rift_obelisk_critical"):
            key = "end_event_" + part
            definition = json.loads(jar.read(ASSETS + "items/" + key + ".json"))
            assert definition["model"]["model"] == "copimineclient:item/" + key
            data = jar.read(ASSETS + "models/item/" + key + ".json")
            models.add(data)
            model = json.loads(data)
            assert model["textures"]["stone"] == "copimineclient:item/rift_lapidary"
            assert len(model["elements"]) >= 6
            for box in model["elements"]:
                assert all(-16 <= a < b <= 32 for a, b in zip(box["from"], box["to"]))
                assert len(box["faces"]) == 6
        assert len(models) == 7
        atlas = ASSETS + "textures/item/rift_lapidary.png"
        assert struct.unpack(">II", jar.read(atlas)[16:24]) == (64, 256)
        assert json.loads(jar.read(atlas + ".mcmeta"))["animation"]["interpolate"]
        assert "me/copimine/client/mixin/RiftMemorialMixin.class" in jar.namelist()
