"""Adapter of actual native campaign for the separately certified arena41 fixture."""
from pathlib import Path
import os
def apply(text,runner):
 snapshot=Path(os.environ["REVIEW_ARENA41_WORLD"]).resolve(strict=True)
 plan=Path(os.environ["REVIEW_ARENA41_PLAN"]).resolve(strict=True)
 assert (snapshot/"forward.ok").is_file() and (snapshot.parent/(snapshot.name+"-rollback")/"reverse.ok").is_file()
 runner=runner.replace("R105_PREBATTLE loaded cells=16053","COMPACT41_PREBATTLE cells=24875").replace("PHASE_III_FURNACE_FULL physicalCells=25739","PHASE_III_FURNACE_FULL physicalCells=39682").replace("gates=35","gates=70").replace("radius=34","radius=41").replace('"34"', '"41"').replace("{0: 34, 1: 34, 2: 34, 3: 34}","{0: 41, 1: 41, 2: 41, 3: 41}")
 runner=runner.replace('assert "COMPACT_CEILING_OK" in log','assert "COMPACT41_CEILING_OK" in log')
 runner=runner.replace('shutil.copytree(source/"live105B/CopiMine",trial/"CopiMine")','shutil.copytree(Path('+repr(str(snapshot))+')/"CopiMine",trial/"CopiMine")')
 anchor='for stale in ('
 assert runner.count(anchor)==1
 runner=runner.replace(anchor,'pplan=Path('+repr(str(plan))+')\nfor path in (pplan/"after").rglob("*"):\n if path.is_file():\n  dst=cfg_dst/path.relative_to(pplan/"after");dst.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(path,dst)\nroute=route_dst/"route.properties";txt=route.read_text();assert "radius=34" in txt;route.write_text(txt.replace("radius=34","radius=41"))\n'+anchor)
 a=text.index(" void geometry(");b=text.index(" public void onInitializeServer()",a)
 text=text[:a]+''' void geometry(ServerLevel w,RiftService r)throws Exception{
      for(int x=122;x<=132;x++)for(int z=123;z<=132;z++)w.getChunk(x,z);
      var a=r.arena();check(CompactArena41.exact(a),"registered radius41 missing");
      var dir=CompactArena41.checked(r.dir(),a);int n=0;
      for(var l:Files.readAllLines(dir.resolve("shell.tsv"))){var v=l.split("\\t");var p=new BlockPos(Integer.parseInt(v[0]),Integer.parseInt(v[1]),Integer.parseInt(v[2]));check(w.getBlockState(p).equals(ArenaPhaseBridge.parse(v[3])),"new shell mismatch "+p);n++;}
      check(n==24875,"shell count");
      for(int x=1944;x<2048;x++)for(int y=72;y<=73;y++){var p=new BlockPos(x,y,2048);check(w.getBlockState(p).getCollisionShape(w,p).isEmpty()&&w.getBlockState(p.below(y-71)).isFaceSturdy(w,p.below(y-71),Direction.UP),"blocked entrance "+p);}
      check(ArenaPhaseBridge.load(r.dir().resolve("arena-phase-bridge"),a)==null,"old outer stage still active");
      System.out.println("COMPACT41_PREBATTLE cells="+n);
    }
    '''+text[b:]
 a=text.index("      var plan=ArenaPhaseBridge.load(",text.index("if(scene.running() && t%40"));b=text.index("\n    }",a)+1
 text=text[:a]+'''      int roof=0;
      var manifest=CompactArena41.checked(r.dir(),r.arena());
      for(var l:Files.readAllLines(manifest.resolve("shell.tsv"))){var v=l.split("\\t");if(!v[1].equals("127"))continue;var roofPos=new BlockPos(Integer.parseInt(v[0]),127,Integer.parseInt(v[2]));check(w.getBlockState(roofPos).equals(ArenaPhaseBridge.parse(v[3])),"roof changed "+roofPos);roof++;}
      check(roof==6889,"wrong expanded roof count");System.out.println("COMPACT41_CEILING_OK cells="+roof+" radius=41 age="+scene.age());}
    '''+text[b:]
 text=text.replace("radius()==34","radius()==41").replace("34*34","41*41").replace("33*33","40*40").replace("2010,64,2010,2086,112,2086","2005,64,2005,2092,128,2092")
 if os.getenv("REVIEW_ACTUAL_CORE_GAZE") in ("0","1","2"):
  prior='var core=r.arena().core();int fixedRadius=r.arena().radius();'
  assert text.count(prior)==1
  text=text.replace(prior,prior+'''if(!w.getBlockState(core).is(Blocks.LODESTONE)){
     core=core.offset(''' + os.getenv("REVIEW_ACTUAL_CORE_GAZE") + ''',0,0);
     check(w.getBlockState(core).isAir()&&w.getBlockState(core.below()).isFaceSturdy(w,core.below(),Direction.UP),"actual free floor absent");
     System.out.println("ACTUAL_NATIVE_CORE_GAZE cell="+core.toShortString());
    }''')
  old='Vec3.atCenterOf(core));'
  assert text.count(old)==2
  text=text.replace(old,'Vec3.atCenterOf(w.getBlockState(core).isAir()?core.below():core));')
 if os.getenv("REVIEW_WALL_THROW")== "1":
  mark="if(CompactHands.grip!=null&&x.getUUID().equals(CompactHands.target)&&!CompactHands.released)"
  assert mark in text
  text=text.replace(mark,"if(WallThrowPlanner.flying(x)){/* normal server player tick owns movement; no fixture teleports or extra impulse */}else "+mark)
 if os.getenv("REVIEW_HAND_NORMAL")=="1":
  m="if(CompactHands.grip.held)x.move(net.minecraft.world.entity.MoverType.SELF,x.getDeltaMovement());"
  assert m in text
  text=text.replace(m,"/* ordinary native doTick owns hand-held movement too */")
 if os.getenv("REVIEW_GRIP_NORMAL")=="1":
  m="else if(arm!=null&&arm.held){x.move(net.minecraft.world.entity.MoverType.SELF,x.getDeltaMovement());}"
  assert m in text
  text=text.replace(m,"else if(arm!=null&&arm.held){/* native doTick owns group movement */}")
  marker='waves = re.findall('
  assert marker in runner
  runner=runner.replace(marker,'assert "IV_HAND_RELEASE nativeThrow=true" in log,"no successful physically held hand throw"\nassert "IV_GRIP_WINDUP" in log,"group windup did not reserve native wall"\n'+marker,1)
 text=text.replace("nativeOpened==35","nativeOpened==70").replace("gates=35","gates=70")
 marker='     check(FinalRoomPortal.complete&&fourth>0&&me.copimine.fabric.world.WorldModule.endOpen(),"physical victory portal failed");'
 assert marker in text
 text=text.replace(marker,marker+'''for(int x=2087;x<=2112;x++)for(int y=72;y<=73;y++){BlockPos p1=new BlockPos(x,y,2048);check(w.getBlockState(p1).getCollisionShape(w,p1).isEmpty(),"blocked post-victory passage "+p1);}System.out.println("COMPACT41_WALKED_EXIT physical=true");''')


 # Extra diagnostics/fixture-only movement for larger room: use real remaining obelisk and actual mouth.
 # No changes to the game scheduler, hit rules or shot speeds.
 hook='}else if(t%12==0)p.connection.teleport(2048.5+2*Math.cos(i),72,2048.5+2*Math.sin(i),0,0);'
 assert hook in text
 text=text.replace(hook,''' }else if(t%12==0){
      var remain=mobs.stream().filter(m->m instanceof Obelisk&&m.isAlive()).findFirst().orElse(null);
      if(remain!=null){
        Vec3 inward=new Vec3(2048.5-remain.getX(),0,2048.5-remain.getZ()).normalize();var dest=remain.position().add(inward.scale(8+((i%3)*1.5))).add(-inward.z*Math.sin(i)*1.5,0,inward.x*Math.sin(i)*1.5);
        var floor=r.bossHazardFloor(dest.x,dest.z,72);if(Double.isFinite(floor)&&w.noBlockCollision(p,p.getBoundingBox().move(dest.add(0,floor-dest.y,0).subtract(p.position()))))p.connection.teleport(dest.x,floor,dest.z,0,0);
      }else p.connection.teleport(2048.5+2*Math.cos(i),72,2048.5+2*Math.sin(i),0,0);
    }''')
 mark="   if(r.wave()==4){"
 assert mark in text
 text=text.replace(mark,mark+'''if(i==0&&t%300==0&&r.state().progress+1==r.state().target)try{
      Object encounter=field(r,"waveFour");var stands=(java.util.List<?>)field(encounter,"stands");var shots=(java.util.Map<?,?>)field(encounter,"shots");
      for(int si=0;si<stands.size();si++)if(r.state().obeliskHealth[si]>0){
        Object st=stands.get(si);var mouth=st.getClass().getDeclaredMethod("mouth");mouth.setAccessible(true);var v=(Vec3)mouth.invoke(st);
        var aim=encounter.getClass().getDeclaredMethod("aimable",Vec3.class,ServerPlayer.class);aim.setAccessible(true);int clear=0;for(var peer:all)if((Boolean)aim.invoke(encounter,v,peer.p))clear++;
        System.out.println("COMPACT41_W4_DIAGNOSTIC slot="+si+" mouth="+v+" nearbyAimable="+clear+" charge="+field(st,"charge")+" shots="+shots.size()+" next="+field(st,"next")+" tick="+t);
      }
    }catch(Exception e){throw new AssertionError(e);}''')
 if os.getenv("REVIEW_ARENA41_RING_EDGE")=="1":
  hook=" boolean qaEchoMixed; int vaultTicks;"
  assert hook in text
  helper=''' long ringProofStart=-1;int ringProofPass;boolean ringProofDone;boolean[] ringEdge=new boolean[6],ringSafe=new boolean[6];
 void ringEdge(RiftService r,ServerLevel w,me.copimine.fabric.RiftMobs.Guardian g){
   if(ringProofDone||g==null||g.phase()!=3)return;
   var lc=RaidHands.controller();var c=lc==null?null:lc.cast;
   if(c==null||c.family!=LastSealController.Family.RING_WAVES||c.wave<=0){
     if(ringProofPass==6){for(int i=0;i<6;i++)check(ringEdge[i]&&!ringSafe[i],"edge ring proof pass "+(i+1)+" hit="+ringEdge[i]+" safeHit="+ringSafe[i]);ringProofDone=true;System.out.println("COMPACT41_EDGE_RING PASS edgeHits=6 safeHits=0 radius=37.0");}return;
   }
   if(c.start!=ringProofStart){ringProofStart=c.start;ringProofPass=0;Arrays.fill(ringEdge,false);Arrays.fill(ringSafe,false);}
   var victim=group.get(0).p;var safe=group.get(1).p;
   if(c.wave!=ringProofPass){
      ringProofPass=c.wave;
      if(ringProofPass<1||ringProofPass>6)throw new AssertionError("bad ring index");
      for(int who=0;who<2;who++){
       var x=who==0?victim:safe;boolean found=false;
       for(double delta:who==0?new double[]{1.1,1.3,1.5,-1.1,-1.3}:new double[]{0,Math.PI,.04,-.04}){
         double ang=c.ringAxis+delta,px=c.root.x+37*Math.cos(ang),pz=c.root.z+37*Math.sin(ang);
         double floor=r.bossHazardFloor(px,pz,72);
         if(!Double.isFinite(floor))continue;
         Vec3 v=new Vec3(px,floor,pz);
         if(!w.noBlockCollision(x,x.getBoundingBox().move(v.subtract(x.position())))||!r.bossClear(g,c.root.add(0,.5,0),v.add(0,.5,0)))continue;
         x.connection.teleport(px,floor,pz,0,0);x.setDeltaMovement(Vec3.ZERO);found=true;break;
       }check(found,"edge proof distinct clear terrain role="+who);
      }
      System.out.println("COMPACT41_RING_EDGE_POS wave="+c.wave+" axis="+c.ringAxis+" victim="+victim.position()+" safe="+safe.position());
   }
   ringEdge[c.wave-1]|=c.hit.contains(victim.getUUID());ringSafe[c.wave-1]|=c.hit.contains(safe.getUUID());
 }
 boolean ringEdgePeer(ServerPlayer x){return !ringProofDone&&ringProofPass>0&&(x==group.get(0).p||x==group.get(1).p);}
 '''
  text=text.replace(hook,helper+hook,1)
  text=text.replace('    int index=0;\n    for(var extra:group){','    ringEdge(r,w,actor);\n    int index=0;\n    for(var extra:group){')
  text=text.replace('else if(arm==null&&t%15==0){','else if(arm==null&&t%15==0&&!ringEdgePeer(x)){')
  # If the test starts before pass1 reaches outer edge, no artificial damage; real collision at r37 does all six.
  runner=runner.replace('    "COMPACT41_PREBATTLE cells=24875",','    "COMPACT41_PREBATTLE cells=24875",\n    "COMPACT41_EDGE_RING PASS edgeHits=6 safeHits=0 radius=37.0",')
 Path(os.environ["COPIMINE_R115_QA_ROOT"]).joinpath("arena41-generated-trial.java.txt").write_text(text,encoding="utf8")
 return text,runner
