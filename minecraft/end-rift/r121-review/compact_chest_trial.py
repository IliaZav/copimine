"""Native isolated T13: compare the small-arena shot speed, actual HP and swept occlusion."""
def apply(s,runner):
 a='if(!r.bossVulnerable(g))return;'
 assert a in s
 lab="""if(g.phase()==1&&r.bossVulnerable(g)){
 var player=q.p;var w0=player.level();var a0=r.arena();var cc=new BlockPos((int)a0.x()+9,(int)a0.y()+20,(int)a0.z()+9);var p0=Vec3.atCenterOf(cc);var block=cc.east();var old=w0.getBlockState(block);
 check(old.isAir()&&w0.getBlockState(cc).isAir()&&w0.getBlockState(block.east()).isAir(),"empty fixture lane");
 var cast=new GuardianDirector.Cast(GuardianDirector.Skill.CHEST,player.getUUID(),0,0,0,0);var fan=new GuardianDirector.Cast(GuardianDirector.Skill.FAN,player.getUUID(),0,0,0,0);
 player.connection.teleport(p0.x+2.35,p0.y-.9,p0.z,0,0);player.stopUsingItem();player.removeAllEffects();player.setAbsorptionAmount(0);
 for(var slot:new net.minecraft.world.entity.EquipmentSlot[]{net.minecraft.world.entity.EquipmentSlot.CHEST,net.minecraft.world.entity.EquipmentSlot.HEAD,net.minecraft.world.entity.EquipmentSlot.LEGS,net.minecraft.world.entity.EquipmentSlot.FEET})player.setItemSlot(slot,net.minecraft.world.item.ItemStack.EMPTY);
 for(int i=0;i<2;i++){if(i==0)w0.setBlockAndUpdate(block,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());else w0.setBlockAndUpdate(block,old);
 var fire=me.copimine.fabric.RiftMobs.FIREBALL.create(w0,net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);fire.fire(g.getId(),-1,0);fire.straight=true;fire.setPos(p0);var raw=new Vec3(.55,0,0);fire.setDeltaMovement(VoidSpeed.launch(raw,fire,cast));check(Math.abs(fire.getDeltaMovement().length()-1.65)<1.e-7&&fire.entityTags().contains(VoidSpeed.CHEST),"wrong velocity/identity");
 w0.addFreshEntity(fire);player.setHealth(player.getMaxHealth());player.setInvulnerableTime(0);float hp=player.getHealth();check(VoidSpeed.chestTick(r,fire)&&!fire.isAlive(),"shot missed collision");float delta=hp-player.getHealth();
 check(Math.abs(delta-(i==0?0:16))<.001,"damage behind wall/clear path: "+i+" got="+delta+" roster="+r.participant(player));
 System.out.println("EDGE_CHEST_COLLISION wall="+(i==0)+" speed="+fire.getDeltaMovement().length()+" radius="+VoidSpeed.RADIUS+" damage="+delta);}
 var f2=me.copimine.fabric.RiftMobs.FIREBALL.create(w0,net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
 check(Math.abs(VoidSpeed.launch(new Vec3(.45,0,0),f2,fan).length()-.9)<1.e-8&&!f2.entityTags().contains(VoidSpeed.CHEST)&&!VoidSpeed.chestTick(r,f2),"fan scope");
 System.out.println("EDGE_CHEST_NATIVE_PASS protectedWall=true speed=1.65 realHP=16 fanUnchanged=true");done=true;s.halt(false);return;}
 """
 s=s.replace(a,lab+a,1)
 a='assert rc == 0, f"Server exited with {rc}"'
 assert runner.count(a)==1
 runner=runner.replace(a,'assert rc == 0 and "EDGE_CHEST_NATIVE_PASS" in log and "MAP_NATIVE FAIL" not in log, log[-5000:]\nprint("NATIVE_CHEST_PASS",trial);sys.exit(0)\n'+a)
 return s,runner
