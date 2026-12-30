"""Copper-black chain wraps embedded in *the same animated forearm bones*, never a floating entity.
The common phase-I/II/IV artist geometry and all gameplay hit shapes are untouched."""
import json, math
MODEL="assets/copimineclient/models/entity/rift_kiln/band.json"
def add(a,b):return tuple(i+j for i,j in zip(a,b))
def mul(a,x):return tuple(i*x for i in a)
def cross(a,b):return (a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
def unit(a):return mul(a,1/math.sqrt(sum(x*x for x in a)))
def r(v):return [round(i,5) for i in v]
def model(raw):
 doc=json.loads(raw);bs={b["name"]:b for b in doc["minecraft:geometry"][0]["bones"]}
 for hand,sign in (("left_hand",-1),("right_hand",1)):
  b=bs[hand+"_low"];assert b['parent']==hand and len(b['cubes'])==2
  uv=b['cubes'][0]['uv']
  for j in range(14):
   a=sign*(j*2*math.pi/9+.45);rad=(math.cos(a),0,math.sin(a))
   # Last link continues towards the wrist socket. Alternate 55° roll so neighbours interlock.
   tangent=unit((-math.sin(a)*sign,.41,math.cos(a)*sign))
   wide=unit(cross(tangent,rad));roll=math.radians(30 if j%2 else -28)
   x=unit(add(mul(wide,math.cos(roll)),mul(rad,math.sin(roll))))
   y=tangent;z=unit(cross(x,y))
   # model cube is rotated about its own pivot; Rz*Ry*Rx
   euler=r(math.degrees(v) for v in (math.atan2(y[2],z[2]),math.asin(max(-1,min(1,-x[2]))),math.atan2(x[1],x[0])))
   mid=(sign*8+2.86*rad[0],21.58+.81*j,.5+2.86*rad[2])
   for dx,dy,sx,sy in ((-.62,0,.39,2.52),(.62,0,.39,2.52),(0,-1.06,.87,.40),(0,1.06,.87,.40)):
    b['cubes'].append(dict(origin=r((mid[0]+dx-sx/2,mid[1]+dy-sy/2,mid[2]-.22)),size=[sx,sy,.44],pivot=r(mid),rotation=euler,uv=uv))
 return (json.dumps(doc,separators=(',',':'))+'\n').encode()
