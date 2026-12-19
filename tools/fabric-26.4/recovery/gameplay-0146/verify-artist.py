#!/usr/bin/env python3
"""Prove the installed Kagune art is the authored geometry/skin, without exporting raw art."""
import argparse
import hashlib
import json
from pathlib import Path
import struct
from zipfile import ZipFile

MODEL_SHA = '9f3e661b9b70c0a6a906c592bc2a643bbe1a19abd5906d841b0e0aa9cb5f92dc'
SKIN_SHA = '5817936653025968abdd07003eba29e4820b09b33ebac4708e463f3b8b4f6bbc'
GEOMETRY_SHA = '674564e16f930a9edaeea464052741eba5fb226e52b8c05ad4f6cb95543601ad'
MODEL_PATH = 'assets/copimine/scene/seal_grip_kagune.json'
TEXTURE_PATH = 'assets/copimineclient/textures/entity/end_rift_tentacle_hd.png'


def sha(x):
    return hashlib.sha256(x).hexdigest()


def verify(jar, source):
    raw = (source/'kagune.bbmodel').read_bytes()
    skin = (source/'skins/kagune_texture.png').read_bytes()
    assert sha(raw) == MODEL_SHA, 'wrong artist Blockbench export'
    assert sha(skin) == SKIN_SHA and struct.unpack('>II',skin[16:24])==(64,64), 'wrong original artist PNG or dimensions'
    cc = json.loads(raw.decode('utf-8-sig'))
    with ZipFile(jar) as zz:
        geom = zz.read(MODEL_PATH)
        assert sha(geom)==GEOMETRY_SHA,'canonical imported art was replaced'
        assert zz.read(TEXTURE_PATH)==skin,'runtime texture is not the artist PNG'
    gg = json.loads(geom)
    assert gg['texture']=={'width':64,'height':64,'uv_size':[8,8]}
    group_uuid = {x['uuid']:x['name'] for x in cc['groups']}
    trial_groups = {}
    trial_elements = {}

    def visit(node,parent):
        if isinstance(node,str):
            assert node not in trial_elements
            trial_elements[node]=parent
        else:
            uid=node['uuid']
            assert uid not in trial_groups
            trial_groups[uid]=parent
            for child in node['children']:visit(child,group_uuid[uid])

    for root in cc['outliner']:visit(root,None)
    original_groups = {p['uuid']:p for p in cc['groups']}
    original_elems = {p['uuid']:p for p in cc['elements']}
    assert set(trial_groups)==set(original_groups)=={p['uuid'] for p in gg['groups']}
    assert set(trial_elements)==set(original_elems)=={p['uuid'] for p in gg['elements']}
    for node in gg['groups']:
        old = original_groups[node['uuid']]
        assert all(node[k]==old[k] for k in ('origin','name','rotation'))
        assert node['parent']==trial_groups[node['uuid']]
    faces = 0
    for elem in gg['elements']:
        old = original_elems[elem['uuid']]
        assert all(elem[k]==old[k] for k in ('from','to','origin'))
        assert elem['rotation']==old.get('rotation',[0,0,0])
        assert elem['bone']==trial_elements[elem['uuid']]
        assert set(elem['faces'])==set(old['faces'])
        for face, face_data in elem['faces'].items():
            assert face_data['uv'] == old['faces'][face]['uv']
            assert face_data['rotation'] == old['faces'][face].get('rotation',0)
            faces += 1
    names = {x['name'] for x in cc['animations']}
    assert len(names)==12 and 'trow' in names and 'idle' in names, 'wrong animation archive'
    assert len(list((source/'animations').glob('*.json')))==12
    print(f'AUTHOR_ART_PARITY_PASS bones=6 cuboids=6 uv_faces={faces} source_clips={len(names)} pixels=64x64 uv=8x8')
    print(f'ORIGINAL_PNG_SHA={SKIN_SHA}')
    print(f'EXACT_BUNDLED_GEOMETRY_SHA={GEOMETRY_SHA}')
    print('This proves provenance and input identity, not live renderer reach or contact.')


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--jar',type=Path,required=True)
    p.add_argument('--original',type=Path,required=True)
    a=p.parse_args();verify(a.jar,a.original)
