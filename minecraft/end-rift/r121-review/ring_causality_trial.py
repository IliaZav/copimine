"""LAB ONLY diagnostic: isolate the actual center block as the ring preflight cause.
Never use these two disposable worlds for production or release stages.
"""
import os
def apply(text,runner):
 clear=os.getenv("REVIEW_DIAG_CLEAR_CENTER")=="1"
 marker='    geometry(w,r);'
 assert text.count(marker)==1
 action='w.setBlock(center,Blocks.AIR.defaultBlockState(),2|16);check(w.getBlockState(center).isAir(),"diagnostic clear");' if clear else ''
 text=text.replace(marker,marker+'''var center=new BlockPos(2048,72,2048);
    check(w.getBlockState(center).is(Blocks.DEEPSLATE_TILES),"actual center changed");
    check(w.getBlockState(center.below()).is(Blocks.DEEPSLATE_TILES),"actual floor changed");
    '''+action+'''System.out.println("RING_CAUSALITY_CENTER_DIAG cleared="+w.getBlockState(center).isAir()+" floor="+w.getBlockState(center.below()));
    ''',1)
 hook='var actor=r.bossMob();'
 assert text.count(hook)==1
 text=text.replace('int vaultTicks;','boolean ringCausalInvoked;int vaultTicks;',1)
 extra='''if(stage==6&&actor!=null&&actor.phase()==3&&r.bossVulnerable(actor)&&!ringCausalInvoked){
     var lc=RaidHands.controller();if(lc!=null&&!lc.active()&&CompactHands.grip==null){
      var a=r.bossArena();double f=r.bossHazardFloor(a.x(),a.z(),a.y());
      boolean valid=false;if(Double.isFinite(f)){var pos=new Vec3(a.x(),f,a.z());var box=actor.getBoundingBox().move(pos.subtract(actor.position()));valid=w.noBlockCollision(actor,box)&&!w.containsAnyLiquid(box);}
      boolean result=PhaseFourRingSupport.preferred(lc,w,actor,q.p,LastSealController.Family.RING_WAVES);
      System.out.println("RING_CAUSALITY_NATIVE floor="+f+" collisionClear="+valid+" result="+result+" center="+w.getBlockState(new BlockPos(2048,72,2048)));
      ringCausalInvoked=true;
      '''
 if clear:
  extra+='check(result,"ring failed even with empty center");'
 else:
  extra+='check(!result,"ring unexpectedly started on blocked center");System.out.println("RING_CAUSALITY_BLOCKED_PASS");done=true;s.halt(false);return;'
 extra+='}}'
 if clear:
  extra+='if(ringCausalInvoked&&ringProofDone){System.out.println("RING_CAUSALITY_CLEAR_PASS");done=true;s.halt(false);return;}'
 text=text.replace(hook,hook+extra)
 old='assert "MAP_NATIVE FAIL" not in log and "FOCUSED_IV_STOP" in log and "FOCUSED_ADMIN_IV" in log'
 i=runner.index(old);j=runner.index('sys.exit(0)',i)+len('sys.exit(0)')
 wanted='RING_CAUSALITY_CLEAR_PASS' if clear else 'RING_CAUSALITY_BLOCKED_PASS'
 runner=runner[:i]+f'assert "MAP_NATIVE FAIL" not in log and "{wanted}" in log\nprint("{wanted}",trial);sys.exit(0)'+runner[j:]
 return text,runner
