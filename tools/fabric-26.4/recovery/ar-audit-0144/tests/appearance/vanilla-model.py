#!/usr/bin/env python3
import hashlib, json, sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as mod, zipfile.ZipFile(sys.argv[2]) as vanilla:
    a=json.loads(mod.read('assets/copimine/items/ar_note.json'))
    b=json.loads(vanilla.read('assets/minecraft/items/diamond_ore.json'))
    assert a==b, f'AR should resolve directly to exactly the vanilla diamond ore model: {a!r} != {b!r}'
    assert 'assets/minecraft/textures/block/diamond_ore.png' not in mod.namelist(), 'AR must not replace the vanilla diamond ore asset'
    png=vanilla.read('assets/minecraft/textures/block/diamond_ore.png')
    assert int.from_bytes(png[16:20],'big')==int.from_bytes(png[20:24],'big')==16
    print('VANILLA_DIAMOND_ORE_MODEL_PASS directModel=minecraft:block/diamond_ore source=official_client textureSHA256='+hashlib.sha256(png).hexdigest())
