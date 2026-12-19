#!/usr/bin/env python3
'''Review ledger: exactly the four disjoint attached-art / scene / roof / earlier-form changes.'''
from pathlib import Path
import hashlib, json, os, sys
root=Path(__file__).resolve().parent
base=Path(sys.argv[1]).resolve(); outputs=[Path(arg).resolve() for arg in sys.argv[2:]]
base_digest='54428400a23e517804e04cc7ac53fc70dc575b42fa4b480e30a3e469f0baa309'
scopes=[('shoulder-tentacles', '''
me/copimine/client/ArtistTentacleRig$Bone
me/copimine/client/ArtistTentacleRig$Clip
me/copimine/client/ArtistTentacleRig$Corner
me/copimine/client/ArtistTentacleRig$Rig
me/copimine/client/ArtistTentacleRig$Sink
me/copimine/client/ArtistTentacleRig
me/copimine/client/SealBodySweepClient
me/copimine/client/SealTentacleStrikeClient$Lease
me/copimine/client/SealTentacleStrikeClient$Mark
me/copimine/client/SealTentacleStrikeClient
me/copimine/fabric/SealBodySweepFrame
me/copimine/fabric/SealBodySweepPose
me/copimine/fabric/SealTentacleStrikePose$Box
me/copimine/fabric/SealTentacleStrikePose$Joint
me/copimine/fabric/SealTentacleStrikePose$Sweep
me/copimine/fabric/SealTentacleStrikePose
me/copimine/fabric/SealTentacleStrikeWire
me/copimine/fabric/event/SealBodySweepController$Lease
me/copimine/fabric/event/SealBodySweepController
me/copimine/fabric/event/mixin/SealTentacleStrikeSlotMixin
''',[]),('phase-iv-cinematic', '''
me/copimine/client/SealArenaRevealMesh$Pose
me/copimine/client/SealArenaRevealMesh
me/copimine/client/SealArenaRevealRenderer$Burst
me/copimine/client/SealArenaRevealRenderer$Candidate
me/copimine/client/SealArenaRevealRenderer$Face
me/copimine/client/SealArenaRevealRenderer$Plate
me/copimine/client/SealArenaRevealRenderer
me/copimine/client/SealCeilingRift$Frame
me/copimine/client/SealCeilingRift$Span
me/copimine/client/SealCeilingRift
me/copimine/client/SealCollapseDebrisLease$Accepted
me/copimine/client/SealCollapseDebrisLease
me/copimine/client/SealVictoryMesh$Aperture
me/copimine/client/SealVictoryMesh
''',[]),('real-ceiling-span','''
me/copimine/fabric/event/mixin/SealDirectorRoofSweepMixin
''',['copimine.seal-collapse.server.mixins.json']),('forms-i-iii','''
me/copimine/fabric/event/EarlyGuardianTerrain$1
me/copimine/fabric/event/EarlyGuardianTerrain
me/copimine/fabric/event/GuardianEarlyContactSink
me/copimine/fabric/guardianearly/mixin/GuardianEarlyDirectorMixin$1
me/copimine/fabric/guardianearly/mixin/GuardianEarlyDirectorMixin
me/copimine/fabric/guardianearly/mixin/GuardianEarlyInfernoMixin
me/copimine/fabric/guardianearly/mixin/GuardianEarlyServiceMixin
me/copimine/fabric/guardianearly/mixin/GuardianEarlyStrikesMixin
''',['copimine.guardian-early-0147.server.mixins.json'])]
def digest(p):
    with p.open('rb') as f: return hashlib.file_digest(f,'sha256').hexdigest()
assert digest(base)==base_digest
plan=dict(version='0.14.7+26.4',base_jar=os.path.relpath(base,root),base_sha256=base_digest,layers=[])
for (name,classes,resources),path in zip(scopes,outputs,strict=True):
    plan['layers'].append(dict(name=name,input_jar=os.path.relpath(base,root),output_jar=os.path.relpath(path,root),paths=sorted([p+'.class' for p in classes.split()]+resources),input_sha256=base_digest,output_sha256=digest(path)))
print(json.dumps(plan,indent=2))
