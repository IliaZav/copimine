"""Use the project's existing signed loopback admin-fixture login, then exercise actual item use and PvP damage (no GUI or prod)."""
from pathlib import Path
import os,sys,subprocess,tempfile
src=Path(__file__).resolve().parent;orig=src.parent/'r115/tests'
runner=(orig/'run_admin115_trial.py').read_text(encoding="utf-8")
runner=runner.replace('"r109/tests/FixturePeer.java"',repr(str((src.parent/'r109/tests/FixturePeer.java').resolve()))) if (src.parent/'r109/tests/FixturePeer.java').exists() else runner
runner=runner[:runner.index('text = log_path.read_text')]+'''
text=log_path.read_text(encoding="utf8",errors="replace")
for line in text.splitlines():
    if "R121_SCYTHE_GAME_" in line:print(line)
if rc or "R121_SCYTHE_GAME_PASS" not in text:sys.exit(1)
'''.replace('sys.exit(1)','raise SystemExit(1)')
head=(orig/'AdminGrantTrial115.java').read_text(encoding='utf8').split('            if (step == 3) {')[0]
head=head.replace('private int tick, step,','private int procs,cleanHits; private int tick, step,')
trial=head+'''
            if(step==3 && tick-releaseTick<140)return;
            if(step==3 && server.getTickCount()%10!=1)return; // old 10-tick cleanup used to overshoot worst at this offset
            if(step==3){
               var seal=Artifacts.ITEMS.get("angel_seal");
               regular.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(seal));
               ok(!regular.getAbilities().mayfly,"unexpected baseline flight");
               ok(seal.use(regular.level(),regular,InteractionHand.MAIN_HAND).consumesAction(),"real seal use");
               ok(regular.getAbilities().mayfly&&regular.getAbilities().flying,"actual flight after click");
               var wings=Artifacts.ITEMS.get("angel_wings");var sealStack=new ItemStack(seal);var wingsStack=new ItemStack(wings);
               ok(regular.getCooldowns().isOnCooldown(sealStack)&&!regular.getCooldowns().isOnCooldown(wingsStack),"seal imposed cooldown on wings");
               regular.setItemInHand(InteractionHand.MAIN_HAND,wingsStack);
               ok(!wings.use(regular.level(),regular,InteractionHand.MAIN_HAND).consumesAction(),"second item extended active flight");
               admin.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(wings));ok(wings.use(admin.level(),admin,InteractionHand.MAIN_HAND).consumesAction(),"distinct wings use");
               ok(admin.getCooldowns().isOnCooldown(wingsStack)&&!admin.getCooldowns().isOnCooldown(sealStack),"wings imposed 300s on seal");
               // Tick independent copies of the actual deadline maps by invoking the native server cooldown.
               var fld=net.minecraft.world.item.ItemCooldowns.class.getDeclaredField("cooldowns");fld.setAccessible(true);
               var secfld=seal.getClass().getDeclaredField("seconds");secfld.setAccessible(true);ok(secfld.getInt(seal)==25&&secfld.getInt(wings)==300,"registration periods");
               for(var item:new Object[][]{{regular,sealStack,500},{admin,wingsStack,6000}}){var who=(ServerPlayer)item[0];var st=(ItemStack)item[1];
                var rec=((java.util.Map<?,?>)fld.get(who.getCooldowns())).get(who.getCooldowns().getCooldownGroup(st));
                var num=rec.getClass().getRecordComponents();var lo=num[0].getAccessor();var hi=num[1].getAccessor();lo.setAccessible(true);hi.setAccessible(true);
                ok(((Integer)hi.invoke(rec))-((Integer)lo.invoke(rec))==(int)item[2],"wrong committed cooldown");}
               peerOp.setGameMode(GameType.CREATIVE);
               peerOp.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(seal));
               ok(!seal.use(peerOp.level(),peerOp,InteractionHand.MAIN_HAND).consumesAction()&&peerOp.getAbilities().mayfly,"existing creative ability");
               admin.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Artifacts.ITEMS.get("kosa_nalogovoy_inspekcii")));
               admin.setPos(victim.getX()-1.6,victim.getY(),victim.getZ());
               var fake=new ItemStack(Items.DIAMOND_ORE);fake.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("АР"));
               var read=Class.forName("me.copimine.fabric.economy.ArNote").getDeclaredMethod("read",ItemStack.class);read.setAccessible(true);
               ok(read.invoke(null,fake)==null,"renamed ore accepted");
               releaseTick=tick;step=4;return;
            }
            if(step==4){
               int dt=tick-releaseTick;
               if(dt>0 && dt<=396 && dt%12==0){
                 victim.setHealth(20);admin.setHealth(10);victim.setPos(admin.getX()+1.6,admin.getY(),admin.getZ());
                 if(victim.hurtServer(victim.level(),admin.damageSources().playerAttack(admin),2f)){
                   if(admin.getHealth()>10){ok(Math.abs(admin.getHealth()-13)<.001f&&Math.abs(victim.getHealth()-15)<.001f,"real hp debit=3, credit=3 hp="+victim.getHealth()+" a="+admin.getHealth());procs++;}
                   else {ok(Math.abs(victim.getHealth()-18)<.001f,"no drain on failed roll");cleanHits++;}
                 }
               }
               if(dt==299)ok(regular.getAbilities().mayfly,"flight expired before 300");
               if(dt==301){ok(!regular.getAbilities().mayfly,"flight lasted beyond 300 ticks");}
               if(dt>=410){ok(procs>0&&cleanHits>0,"random branches "+procs+"/"+cleanHits);System.out.println("R121_SCYTHE_GAME_ROLL proc="+procs+" nonProc="+cleanHits+" renamedOreDenied=true");
                 ok(!regular.getAbilities().mayfly&&!regular.getAbilities().flying&&regular.hasEffect(MobEffects.SLOW_FALLING),"flight cleanup");
                 ok(peerOp.getAbilities().mayfly,"creative flight lost");
                 System.out.println("R121_SCYTHE_GAME_PASS flight299=true flight301=false activationModulo10=1 priorCreative=true pvpDrain=true realDamage=true");
                 step=5;server.halt(false);
               }
            }
        }catch(Throwable e){System.out.println("R121_SCYTHE_GAME_FAIL "+e.getClass().getName()+": "+e.getMessage());server.halt(false);}
    }
}
'''
with tempfile.TemporaryDirectory(prefix='r121-scythe-fabric-') as name:
 t=Path(name);(t/'AdminGrantTrial115.java').write_text(trial,encoding='utf8');f=t/'run.py';f.write_text(runner,encoding='utf8')
 subprocess.run([sys.executable,str(f)],check=True)
