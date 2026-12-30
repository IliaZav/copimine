"""Actual packet-driven giant test. No production changes. Arrive in two visible hit cells
and one safe cell, permit normal server movement, then audit native attributed damage."""
def apply(s,runner):
 marker=' boolean qaEchoMixed; int vaultTicks;'
 assert marker in s
 helper="""
 long giantProofId=-1;boolean giantProofDone;int[] giantRoles=new int[3];boolean giantLive;
 boolean giantProofPeer(ServerPlayer p){return giantLive&&(p==group.get(2).p||p==group.get(3).p||p==group.get(4).p);}
 void giantProof(RiftService r,ServerLevel w){
   if(giantProofDone||r.bossMob()==null||r.bossMob().phase()!=3)return;
   var f=ArtistReplay.giant;
   if(f==null){if(giantLive){giantLive=false;giantProofDone=true;System.out.println("GIANT_NATIVE_PROOF_FINISH serial="+giantProofId);}return;}
   if(f.castId()==giantProofId)return;
   giantProofId=f.castId();giantLive=true;
   check(w.getGameTime()-f.startTick()<me.copimine.fabric.GiantTentacleMotion.WARNING,"received warning packet late");
   var line=me.copimine.fabric.GiantTentacleMotion.footprint(f);
   for(int role=0;role<3;role++){
      var p=group.get(role+2).p;boolean found=false;
      for(int k:role==0?new int[]{12,10,14,9,16}:role==1?new int[]{21,19,23,17,20}:new int[]{12,16,19,10}){
        var v=line[k];var cross=new Vec3(-Math.sin(f.yaw()),0,Math.cos(f.yaw()));
        if(role==2)v=v.add(cross.scale(6));
        var ground=r.bossHazardFloor(v.x,v.z,f.y());if(!Double.isFinite(ground)||Math.abs(ground-f.y())>.45)continue;
        Vec3 dest=new Vec3(v.x,ground,v.z);AABB bb=p.getBoundingBox().move(dest.subtract(p.position()));if(!w.noBlockCollision(p,bb))continue;
        boolean actual=false;for(int a=me.copimine.fabric.GiantTentacleMotion.RELEASE;a<=me.copimine.fabric.GiantTentacleMotion.DAMAGE_END;a++)actual|=me.copimine.fabric.GiantTentacleMotion.hit(f,a,bb);
        if(actual!=(role<2))continue;
        p.connection.teleport(dest.x,dest.y,dest.z,0,0);p.setDeltaMovement(Vec3.ZERO);giantRoles[role]=p.getId();found=true;break;
      }
      check(found,"giant proof no position role "+role);System.out.println("GIANT_NATIVE_PROOF_ROLE role="+role+" player="+giantRoles[role]+" pos="+p.position());
   }
 }
 """
 s=s.replace(marker,helper+marker,1)
 marker='    ringEdge(r,w,actor);'
 assert marker in s;s=s.replace(marker,'    giantProof(r,w);\n'+marker,1)
 marker='else if(arm==null&&t%15==0&&!ringEdgePeer(x))'
 assert marker in s;s=s.replace(marker,'else if(arm==null&&t%15==0&&!ringEdgePeer(x)&&!giantProofPeer(x))',1)
 needle='waves = re.findall('
 assert needle in runner
 runner=runner.replace(needle,'''roles={int(a):int(b) for a,b in re.findall(r"GIANT_NATIVE_PROOF_ROLE role=(\\d+) player=(\\d+)",log)}
assert set(roles)=={0,1,2},"giant cast didn't deliver all role samples"
ss=log.index("GIANT_NATIVE_PROOF_ROLE role=0");end=log.index("GIANT_NATIVE_PROOF_FINISH",ss)
segment=log[ss:end];h=[int(p) for p in re.findall(r"IV_GIANT_HIT player=(\\d+)",segment)]
assert h.count(roles[0])==1 and h.count(roles[1])==1 and roles[2] not in h and len(h)==len(set(h)),(roles,h)
assert "IV_GIANT_END" in segment and "age=156" in segment,segment[-2000:]
print("GIANT_NATIVE_PACKET_DAMAGE PASS two inside exactly once, safe outside untouched",roles,h)
'''+needle,1)
 return s,runner
