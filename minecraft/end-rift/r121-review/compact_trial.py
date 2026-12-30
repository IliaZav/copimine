"""Adapt the original 7-wave/outer-arena acceptance criteria to the explicitly requested 6-wave/small-arena scenario."""
from pathlib import Path
import tempfile,subprocess,sys,os
base=Path(__file__).parent.resolve()
orig=(base/'test_event_review.py').read_text(encoding="utf8")
start='    (dest/"run_cmend115.py").write_text(runner,encoding="utf-8")'
extra='''    import re
    runner=runner.replace("range(1, 8)","(1,2,3,4,5,7)").replace("1, 2, 3, 4, 5, 6, 7","1, 2, 3, 4, 5, 7").replace("official=true radius=58","official=true radius=34").replace("3: 58","3: 34")
    for x in ("IV_STAGE_CONTACT_HANDOFF","provenContact=true","R105_CONCURRENT","R106_TACTICAL_PICK","R106_SCATTER_VOLLEY","R106_ERUPTION_CASCADE","R106_CROSS_START","R106_CROSS_END","R106_IMPLOSION_START","R106_IMPLOSION_END"):
        assert ('    "'+x+'",') in runner
        runner=runner.replace('    "'+x+'",','')
    a='assert {"FORGE", "KILN", "METEORS"} <= set'
    assert a in runner
    runner=runner.replace(a,'assert {"KILN","METEORS"} == set')
    marker='waves = re.findall('
    runner=runner.replace(marker,'for forbidden in ("PHASE_BRIDGE_EXPAND","R106_CROSS_START","R106_IMPLOSION_START","R106_ERUPTION_CASCADE","R106_SCATTER_VOLLEY","CALDERA_CAST kind=FORGE","R106_STORM_START"):\\n    assert forbidden not in log, forbidden\\nassert "COMPACT_CEILING_OK" in log\\n'+marker)
'''
assert orig.count(start)>=1
orig=orig.replace(start,extra+start,1)
start='    if os.environ.get("REVIEW_EXTEND_IV_COVERAGE")=="1":'
extra='''    # Same original native world and peers; assert exact wave sequence and disallow console fallback, rather than fake a sixth clear.
    text=text.replace('double d=index==0?3.5:9+index;', 'double d=index==0?2.7:9+index;')
    text=text.replace('if(arm!=null&&arm.held){','if(CompactHands.grip!=null&&x.getUUID().equals(CompactHands.target)&&!CompactHands.released){if(CompactHands.grip.held)x.move(net.minecraft.world.entity.MoverType.SELF,x.getDeltaMovement());}else if(arm!=null&&arm.held){')
    text=text.replace('visited.size()==7','visited.equals(Set.of(1,2,3,4,5,7))')
    a=text.index('if(scene.running()&&scene.age()>=443');b=text.index('    if(!r.bossVulnerable(g))',a)
    text=text[:a]+\'''if(scene.running() && t%40==0 || !scene.running() && t%180==0){
      check(r.bossArena().radius()==34,"outer expansion");
      var plan=ArenaPhaseBridge.load(r.dir().resolve("arena-phase-bridge"),r.arena());int roof=0;
      for(var c:plan.cells())if(c.pos().getY()==112){if(!w.getBlockState(c.pos()).equals(c.before()))throw new AssertionError("small roof changed "+c.pos());roof++;}
      check(roof==4761,"wrong roof fixture count");System.out.println("COMPACT_CEILING_OK cells="+roof+" radius=34 age="+scene.age());}
    }
\'''+text[b:]
    text=text.replace('if(stage==0){','if(stage==0){check(CompactFlow.next(5)==7&&CompactFlow.next(7)==8,"route");')
'''
assert orig.count(start)>=1
orig=orig.replace(start,extra+start,1)
orig=orig.replace('{"scatter","ring-waves","sector","eruption","kagune-guard","tentacle-strike","grab","body-sweep","body-sever"}','{"ring-waves","hand-grab","grab","ring-waves","hand-grab","grab"}')
marker="    text=text.replace('visited.size()==7'"
marker2='    if os.environ.get("REVIEW_EXTEND_IV_COVERAGE")=="1":'
assert marker2 in orig
orig=orig.replace(marker2,'    text=text.replace(\'    var echo=EchoNative.armed(r,p.getUUID());\',\'\'\'    var echo=EchoNative.armed(r,p.getUUID());\n    if(echo!=null&&echo.isAlive()&&r.waveSevenReady(p)){\n     var other=all.get((i+1)%all.size()).p;\n     if(EchoNative.victim(r,echo,p)!=EchoNative.canReceivePlayerHit(r,echo,p)||EchoNative.victim(r,echo,other)||EchoNative.canReceivePlayerHit(r,echo,other))throw new AssertionError("Echo permissions");\n     if(i==all.size()-1&&t%60!=0)continue;\n     if(i==all.size()-1&&EchoNative.cleared(r,all.getFirst().p.getUUID())&&!qaEchoMixed){qaEchoMixed=true;System.out.println("NATIVE_ECHO_MIX priorWinner=true activeOther=true crossDamageDenied=true");}\n    }\'\'\')\n    text=text.replace(\'int vaultTicks;\',\'boolean qaEchoMixed; int vaultTicks;\')\n'+marker2,1)
if os.environ.get("REVIEW_EDGE_FIXTURES")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    assert orig.count(marker)==1
    orig=orig.replace(marker,"    import compact_edge_cases\n    text,runner=compact_edge_cases.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_AMBIENT_FIXTURE")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import compact_ambient_trial\n    text,runner=compact_ambient_trial.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_CHEST_FIXTURE")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import compact_chest_trial\n    text,runner=compact_chest_trial.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_HYDRO_FIXTURE")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import compact_hydro_trial\n    text,runner=compact_hydro_trial.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_POOL_CRASH")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import compact_pool_crash\n    text,runner=compact_pool_crash.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_LEGACY_FIXTURE")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import compact_legacy_trial\n    text,runner=compact_legacy_trial.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_ARENA41_WORLD"):
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import arena41_adapter\n    text,runner=arena41_adapter.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_GIANT_PROOF")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import giant_trial\n    text,runner=giant_trial.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_GRIP_FAST")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import grip_focus_trial\n    text,runner=grip_focus_trial.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
if os.environ.get("REVIEW_RING_CAUSALITY")=="1":
    marker='    (dest/"CmEndTrial115.java").write_text('
    orig=orig.replace(marker,"    import ring_causality_trial\n    text,runner=ring_causality_trial.apply(text,runner)\n    (dest/'run_cmend115.py').write_text(runner,encoding='utf8')\n"+marker)
exec(compile(orig,str(base/'test_event_review.py'),"exec"),{'__file__':str(base/'test_event_review.py'),'__name__':'__main__'})

