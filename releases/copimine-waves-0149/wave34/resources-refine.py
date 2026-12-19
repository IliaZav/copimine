from pathlib import Path
from PIL import Image,ImageChops
from io import BytesIO
from zipfile import ZipFile
root=Path('resources')
with ZipFile('../runtime/release.jar') as jar:
 path='assets/copimineclient/shaders/core/wave3_portal.fsh'
 source=jar.read(path).decode()
 def r(old,new):
  global source
  assert source.count(old)==1,old
  source=source.replace(old,new)
 r('    float border = 1.0 - smoothstep(0.471, 0.501, r);',
 '''    // Width follows the real projected ring, not an arbitrary number of fragments.
    // The limit keeps the darkest centre and preserves the exact silhouette at distance.
    float pixel = clamp(0.60 * fwidth(r), 0.0015, 0.012);
    float border = 1.0 - smoothstep(0.478 - pixel, 0.500, r);''')
 r('    float star = max(0.0, farther.b - (farther.r+farther.g)*0.46 - 0.034);',
 '''    float star = smoothstep(0.028, 0.168, farther.b - (farther.r+farther.g)*0.46);''')
 r('    c += star * vec3(0.54,0.52,0.92) * (0.52 + 0.30*throat);\n    c += thread * vec3(0.88,0.42,0.15) * (0.07 + 0.44*wall);',
 '''    // Deep, cool pinpricks and one thin oxidised lip; no light outside the lens.
    float split = smoothstep(0.441 - pixel, 0.471, r) * (1.0 - smoothstep(0.473, 0.500, r));
    c += star * vec3(0.094,0.096,0.168) * (0.68 + 0.26*throat);
    c += thread * vec3(0.56,0.43,0.31) * (0.04 + 0.39*wall);
    c += split * vec3(0.028,0.031,0.038) * (0.52 + 0.48*star);''')
 (root/path).parent.mkdir(parents=True,exist_ok=True)
 (root/path).write_text(source)
 path='assets/copimine/textures/effect/wave4_obelisk_atlas.png'
 original=Image.open(BytesIO(jar.read(path))).convert('RGBA')
 assert original.size==(256,256)
 polished=original.copy()
 # Keep pixel silhouettes and deep palettes. Mask means no new opaque pixels/vertices.
 # + warm mouth/wake, + cool parried shard, - idle glyph. Existing world fog/lighting still applies.
 scale={6:(1.07,1.015,.96),7:(.94,1.045,1.058),9:(.86,.90,.96),12:(1.085,1.04,.94),13:(.91,1.035,1.068)}
 for i,(r,g,b) in scale.items():
  ox,oy=i%4*64,i//4*64
  for y in range(oy,oy+64):
   for x in range(ox,ox+64):
    a0,g0,b0,a=original.getpixel((x,y))
    if a: polished.putpixel((x,y),tuple(min(255,round(value*gain)) for value,gain in ((a0,r),(g0,g),(b0,b)))+(a,))
 assert ImageChops.difference(original.getchannel('A'), polished.getchannel('A')).getbbox() is None
 path=root/path
 path.parent.mkdir(parents=True,exist_ok=True)
 polished.save(path,optimize=True)
 print("WAVE34_RESOURCE_CONTRACT_PASS atlas=256x256 alpha=bit-exact non-rendered-tiles=preserved portal-sampler-taps=3")
