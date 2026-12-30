"""Run a shortest-path ten-peer native fixture, stop after verifying the spawn restriction scope."""
def apply(s,runner):
 def edit(a,b):
  nonlocal s
  assert s.count(a)==1,(a,s.count(a));s=s.replace(a,b)
 edit('boolean qaEchoMixed;', '''net.minecraft.world.entity.Mob an,as,ae;net.minecraft.world.entity.animal.wolf.Wolf aw;net.minecraft.world.phys.Vec3 startAmbient;int aTick=-1;boolean qaEchoMixed;'''.replace('Mob an,as,ae','Mob an,asumm,ae'))
 a='var w=s.overworld();var r=RiftService.get();int t=s.getTickCount();'
 edit(a,a+'''
 if(stage==8&&r.wave()==1&&aTick==-1&&ArenaAmbient.armed(r)){
 var a=r.arena();var inside=new BlockPos((int)a.x()+12,(int)a.y(),(int)a.z()+12);startAmbient=Vec3.atBottomCenterOf(inside);
 check(ArenaAmbient.blocked(w,inside)&&!ArenaAmbient.blocked(w,inside.offset(65,0,0))&&!ArenaAmbient.blocked(s.getLevel(net.minecraft.world.level.Level.END),inside),"world/bounds leaked");
 var nat=net.minecraft.world.entity.EntitySpawnReason.NATURAL;var summ=net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED;
 an=net.minecraft.world.entity.EntityTypes.ZOMBIE.create(w,nat);asumm=net.minecraft.world.entity.EntityTypes.ZOMBIE.create(w,summ);ae=net.minecraft.world.entity.EntityTypes.ZOMBIE.create(w,nat);aw=net.minecraft.world.entity.EntityTypes.WOLF.create(w,nat);
 int i=0;for(var m:new net.minecraft.world.entity.Mob[]{an,asumm,ae,aw}){var point=startAmbient.add(i*2,0,0);m.setPos(point);m.finalizeSpawn(w,w.getCurrentDifficultyAt(m.blockPosition()),m==asumm?summ:nat,null);m.setNoAi(true);if(m==ae)m.setCustomName(net.minecraft.network.chat.Component.literal("QA_named_protected"));if(m==aw)aw.tame(q.p);check(w.addFreshEntity(m),"failed input actor");i++;}
 check(ArenaAmbient.origin.get(an)==nat&&ArenaAmbient.origin.get(asumm)==summ,"creation reason hook missing");aTick=t;}
 if(aTick>0&&t-aTick>=45){var a=r.arena();check(an.isAlive()&&an.level()==w&&!ArenaAmbient.xyz(a,an.getX(),an.getY(),an.getZ())&&ArenaAmbient.moved.containsKey(an.getUUID()),"ambient not safely relocated");
 for(var m:new net.minecraft.world.entity.Mob[]{asumm,ae,aw})check(m.isAlive()&&m.level()==w&&ArenaAmbient.xyz(a,m.getX(),m.getY(),m.getZ())&&!ArenaAmbient.moved.containsKey(m.getUUID()),"protected actor affected");
 check(aw.isTame(),"pet lost");System.out.println("EDGE_AMBIENT_PASS boundedWorld=true safeNaturalRelocation=true summonedRetained=true namedRetained=true petRetained=true");done=true;s.halt(false);return;}
 ''')
 a='assert rc == 0, f"Server exited with {rc}"';assert runner.count(a)==1
 runner=runner.replace(a,'assert rc == 0 and "EDGE_AMBIENT_PASS" in log and "MAP_NATIVE FAIL" not in log, log[-4500:]\nprint("NATIVE_AMBIENT_PASS",trial);sys.exit(0)\n'+a)
 return s,runner
