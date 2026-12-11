"""Author cast beats on the user's existing Guardian bones; never rewrite geometry/UVs."""
from pathlib import Path
import argparse
import json
from generate_guardian_cocoon_animations import document

OUTPUT=Path(__file__).resolve().parents[1]/"src/main/resources/assets/copimineclient/models/entity/end_rift_guardian/animations"

def pose(body, head, arm, spread, forearm):
    return {
        "body":{"rotation":[body,0,0]},
        "head":{"rotation":[head,0,0]},
        "left_hand":{"rotation":[arm,-8 if arm else 0,-spread]},
        "right_hand":{"rotation":[arm,8 if arm else 0,spread]},
        "left_hand_low":{"rotation":[forearm,0,0]},
        "right_hand_low":{"rotation":[forearm,0,0]},
    }

NEUTRAL=pose(0,0,0,0,0)
CHARGED=pose(-12,8,-65,20,-38)
FOLLOW=pose(12,-6,-18,12,8)
CLIPS={
    "cast_charge":(1.0,[(0,NEUTRAL),(.18,pose(8,-5,12,8,-8)),
                            (.55,pose(-7,4,-40,28,-28)),(.85,CHARGED),(1,CHARGED)]),
    "cast_release":(1.0,[(0,CHARGED),(.1,pose(4,-4,-92,8,18)),
                           (.24,pose(18,-10,-52,14,24)),(.4,FOLLOW),
                           (.6,pose(5,-3,-9,6,3)),(1.0,NEUTRAL)]),
    "cast_recovery":(.6,[(0,FOLLOW),(.2,pose(5,-3,-9,6,3)),(.6,NEUTRAL)]),
    # FinalStrikePolicy impact=40 ticks: the committed two-second warning ends
    # in the release pose, not partway through an unrelated nine-second slam.
    "final_strike":(2.3,[(0,NEUTRAL),(.4,CHARGED),
        (1.2,pose(-22,12,-115,28,-45)),(1.9,pose(-24,15,-125,30,-48)),
        (2.0,pose(22,-15,-42,10,20)),(2.3,FOLLOW)]),
}

def forge_pose(body, drop, head, arms, spread, forearms, bend, twist=0):
    frame=pose(body,head,arms,spread,forearms)
    frame["body"]={"rotation":[body,twist,0],"position":[0,drop,0]}
    frame["left_hand"]["rotation"][0]+=twist
    frame["right_hand"]["rotation"][0]-=twist
    frame["group5"]={"rotation":[bend,0,0]}
    frame["group6"]={"rotation":[bend,0,0]}
    frame["group"]={"rotation":[-bend*1.35,0,0]}
    frame["group2"]={"rotation":[-bend*1.35,0,0]}
    return frame


CLIPS["forge_channel"]=(3.0,[
    (0,NEUTRAL),(.35,forge_pose(8,-.4,-5,-22,13,-12,7)),
    (.95,forge_pose(-8,0,6,-57,30,-32,4,-8)),
    (1.55,forge_pose(-14,.5,10,-74,33,-40,1,7)),
    (2.24,forge_pose(9,-1,-5,-47,20,-42,13,-4)),
    (2.75,forge_pose(-15,.7,9,-90,26,-32,0)),
    (3.0,CHARGED),
])
CLIPS["forge_slam"]=(1.95,[
    (0,CHARGED),(.28,forge_pose(11,-1,-8,-56,30,-30,14)),
    (.82,forge_pose(-15,.5,9,-115,15,-26,5)),
    (1.31,forge_pose(-23,.8,14,-134,17,-35,7)),
    (1.4,forge_pose(36,-4.5,-21,-31,17,28,32)),
    (1.54,forge_pose(29,-3.9,-17,-25,19,21,26)),
    (1.95,forge_pose(12,-1,-5,-14,9,6,9)),
])


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check",action="store_true")
    args=parser.parse_args()
    for name,(length,frames) in CLIPS.items():
        path=OUTPUT/f"{name}.animation.json"
        expected=(json.dumps(document(name,length,frames),indent=2)+"\n").encode("utf-8")
        if args.check:
            if not path.is_file() or path.read_bytes()!=expected:
                raise SystemExit(f"Authored cast clip differs: {path}")
        else:path.write_bytes(expected)
        print(f"{name}: {length}s, {len(frames)} key poses")

if __name__=="__main__":main()
