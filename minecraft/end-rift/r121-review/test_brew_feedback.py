"""Extend the existing native paid-press trial: prove success/error feedback over a real joined peer connection."""
from pathlib import Path
import os,subprocess,sys,tempfile
project=Path(os.environ["COPIMINE_R115_QA_ROOT"]).parent/"source/minecraft/end-rift"
runner=(project/"r121/tests/run_brew121.py").read_text(encoding="utf-8").replace("source=Path(__file__).resolve().parents[2]","source=Path("+repr(str(project))+")")
source=(project/"r121/tests/BrewHint121Trial.java").read_text(encoding="utf-8")
anchor="    void start(ServerLevel w)"
helper='''    List<Object> live(){var c=MatrixHeadless.CHANNELS.get(p.getUUID());c.runPendingTasks();c.flushOutbound();return List.copyOf(c.outboundMessages());}
    int fuelPackets(){return (int)live().stream().filter(o->o instanceof ClientboundLevelParticlesPacket a
       &&a.particle()==net.minecraft.core.particles.ParticleTypes.SMALL_FLAME&&a.count()==4).count();}
    int anvils(){return (int)live().stream().filter(o->o instanceof ClientboundSoundPacket a
       &&a.getSound().value()==net.minecraft.sounds.SoundEvents.ANVIL_USE).count();}
    int successText(){return (int)live().stream().map(o->o instanceof ClientboundSystemChatPacket a?a.content().getString():o instanceof ClientboundSetActionBarTextPacket a?a.text().getString():"")
        .filter(x->x.contains("Завод запущен")||x.contains("Топка подогрета")).count();}
'''
source=source.replace(anchor,helper+anchor)
old='if(n==7)click(w,v,"iron_ingot",true);'
source=source.replace(old,'''if(n==7){int a=anvils(),txt=successText();click(w,v,"iron_ingot",true);
req(anvils()==a+1&&successText()==txt,"commission packet mismatch anvil "+a+"->"+anvils()+" text="+successText());}''')
old='click(w,v.below(),"coal_block",false);'
assert source.count(old)==1
source=source.replace(old,'''int packets=fuelPackets(),txt=successText();click(w,v.below(),"coal_block",false);
req(fuelPackets()==packets+1&&successText()==txt,"actual manual fuel feedback "+packets+"->"+fuelPackets());
int saved=s.fuelTicks;float heat=s.heatCharge;int check=fuelPackets(); var module=BrewLabModule.instance();
var junk=new ItemStack(Items.DIRT);req(module.golemStoke(s,v.below(),junk)==junk&&fuelPackets()==check,"bad worker fuel consumed/emitted");
s.fuelTicks=0;s.heatCharge=.5f;var consumed=module.golemStoke(s,v.below(),new ItemStack(Items.COAL_BLOCK));req(consumed.isEmpty()&&s.fuelTicks>0&&fuelPackets()==check+1,"accepted worker fuel no commit/cue");
s.fuelTicks=s.maxFuelTicks*2;s.heatCharge=1;int count=fuelPackets();var full=new ItemStack(Items.COAL_BLOCK);req(module.golemStoke(s,v.below(),full)==full&&fuelPackets()==count,"full worker charged");
s.fuelTicks=saved;s.heatCharge=heat;System.out.println("R121_WORKSHOP_FEEDBACK PASS anvil=1 successText=0 acceptedManualFuel=4flames acceptedWorkerFuel=4flames invalidOrFullFuel=0");''')
with tempfile.TemporaryDirectory() as t:
 t=Path(t);f=t/"BrewHint121Trial.java";f.write_text(source,encoding='utf-8')
 key='files.append(source/"r121/tests/BrewHint121Trial.java")';assert runner.count(key)==1
 run=t/"run.py";run.write_text(runner.replace(key,"files.append(Path("+repr(str(f))+"))"),encoding='utf8')
 subprocess.run([sys.executable,str(run),"hints"],check=True)
