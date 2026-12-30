"""Use the existing paid/earned natural ten-player scenario; test the *actual* final command before native restart."""
from pathlib import Path
import os,sys,subprocess,tempfile,shutil
import wall_test_source as wt
root=Path(os.environ["COPIMINE_R115_QA_ROOT"]).parent/"source/minecraft/end-rift"
with tempfile.TemporaryDirectory() as t:
    top=Path(t); old=root/"r115/tests/audit"; dest=top/"r115/tests/audit";dest.mkdir(parents=True)
    fix=top/"r109/tests/FixturePeer.java";fix.parent.mkdir(parents=True);shutil.copy2(root/"r109/tests/FixturePeer.java",fix)
    runner=(old/"run_cmend115.py").read_text(encoding="utf-8")
    if os.environ.get("REVIEW_TRACE_GRIP")=="1":
        trace=Path(__file__).with_name("GripObservations.java").resolve(strict=True)
        runner=runner.replace('str(qa_source/"CmEndTrial115.java"), str(lane_src)',repr(str(trace))+', str(qa_source/"CmEndTrial115.java"), str(lane_src)').replace('"mixins":["LaneWalker"]','"mixins":["LaneWalker","GripObservations"]')
    roof=os.environ.get("REVIEW_ROOF_WORLD");plan=os.environ.get("REVIEW_ROOF_PLAN")
    if roof or plan:
        assert roof and plan
        roof=Path(roof).resolve(strict=True);plan=Path(plan).resolve(strict=True)
        assert (roof/"roof-forward.ok").is_file() and (roof/"CopiMine").is_dir()
        runner=runner.replace('shutil.copytree(source/"live105B/CopiMine",trial/"CopiMine")',
                              'shutil.copytree(Path('+repr(str(roof/"CopiMine"))+'),trial/"CopiMine")')
        anchor='for stale in ('
        assert runner.count(anchor)==1
        runner=runner.replace(anchor,'pplan=Path('+repr(str(plan))+')\nfor path in (pplan/"after").rglob("*"):\n if path.is_file():\n  key=path.relative_to(pplan/"after"); assert (cfg_dst/key).read_bytes()==(pplan/"before"/key).read_bytes();shutil.copy2(path,cfg_dst/key)\n'+anchor)
    if os.environ.get("REVIEW_CRASH_WALL")=="1":
        anchor='assert rc == 0, f"Server exited with {rc}"'
        assert runner.count(anchor)==1
        runner=runner.replace(anchor,wt.RUNNER+'\n'+anchor)
    companion=os.environ.get("REVIEW_SPELL_COMPANION")
    if companion:
        companion=Path(companion).resolve(strict=True)
        assert companion.name.startswith("LAB-ONLY-")
        key='shutil.copy(mod, trial / "mods/CopiMine.jar")'
        assert runner.count(key)==1
        runner=runner.replace(key,key+'\nshutil.copy2(Path('+repr(str(companion))+'),trial/"mods/lab-spells.jar")').replace('"-Dcopimine.ac.testMode=true"','"-Dcopimine.ac.testMode=true","-Dcopimine.qa.spellReview=true"')
    (dest/"run_cmend115.py").write_text(runner,encoding="utf-8")
    text=(old/"CmEndTrial115.java").read_text(encoding="utf-8")
    if os.environ.get("REVIEW_EXTEND_IV_COVERAGE")=="1":
        assert text.count("vaultTicks<1800")==2
        text=text.replace("vaultTicks<1800","vaultTicks<7200") # longer authentic fight, identical required assertions
    key="if(t%12==0&&p.distanceTo(g)<4.0)g.hurtServer(w,w.damageSources().playerAttack(p),65f);"
    assert text.count(key)==1
    repl="""if(t%12==0&&p.distanceTo(g)<4.0){
          if(g.phase()!=3)g.hurtServer(w,w.damageSources().playerAttack(p),65f);
          else {
             float hp=g.getHealth();
             s.getCommands().performPrefixedCommand(group.get(1).p.createCommandSourceStack(),"cmend damage 10000");
             check(r.phase()==EventPhase.BOSS_ACTIVE&&g.getHealth()==hp,"ordinary user entered admin final");
             s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"cmend damage 10000");
             check(r.phase()==EventPhase.BOSS_ACTIVE&&g.getHealth()==hp,"unattributed console partially damaged boss");
             s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmend damage 10000");
             check(r.phase()==EventPhase.BOSS_FINISH,"admin lethal command did not start native victory");
             System.out.println("R121_ADMIN_FINAL_PASS ordinaryDenied=true consoleNoMutation=true adminStarted=true commonVictory=true naturalKill=false");
          }
       }"""
    if companion:
        hook='if(!r.bossVulnerable(g))return;'
        assert text.count(hook)==1
        text=text.replace(hook,hook+'''int ii=activeTicks[g.phase()];
         String[][] wants={{"beam-heart","swipe","slam","fan"},{"geyser-normal","geyser-line","geyser-super","chest"}, {}, {"scatter","ring-waves","sector","eruption","kagune-guard","tentacle-strike","grab","body-sweep","body-sever"}};
         if(ii%220==15 && ii/220<wants[g.phase()].length){
           if(ii==15 && g.phase()==0){
             var perm=Class.forName("me.copimine.fabric.event.SpellReview").getDeclaredMethod("source",net.minecraft.commands.CommandSourceStack.class);perm.setAccessible(true);
             check(!(Boolean)perm.invoke(null,group.get(1).p.createCommandSourceStack()) && !(Boolean)perm.invoke(null,s.createCommandSourceStack()) && (Boolean)perm.invoke(null,q.p.createCommandSourceStack()),"review permission");
             System.out.println("LAB_SPELL_REVIEW PERMS native ordinaryDenied consoleDenied signedOperatorAccepted");}
           String requested=wants[g.phase()][ii/220];
           s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmreview cancel");
           s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmreview cast "+requested);}
        ''')
    if os.environ.get("REVIEW_NATURAL_FINAL")=="1":
        repl='''if(t%12==0&&p.distanceTo(g)<4.0)g.hurtServer(w,w.damageSources().playerAttack(p),65f);'''
    if os.environ.get("REVIEW_RECORD_SPELLS")=="1":
        companion_trace=Path(__file__).with_name("ArtistReplay.java").resolve(strict=True)
        assert runner.count('str(qa_source/"CmEndTrial115.java"), str(lane_src)')==1
        runner=runner.replace('str(qa_source/"CmEndTrial115.java"), str(lane_src)',repr(str(companion_trace))+', str(qa_source/"CmEndTrial115.java"), str(lane_src)')
        anchor='sniffR106(q);'
        assert text.count(anchor)==1
        text=text.replace(anchor,'var recordedParty=new java.util.ArrayList<>(group);recordedParty.add(q);ArtistReplay.record(r,w,r.bossMob(),recordedParty,q,t);'+anchor)
        (dest/"run_cmend115.py").write_text(runner,encoding="utf-8")
    if os.environ.get("REVIEW_COMMAND_CLOCK")=="1":
        anchor='if(!r.bossVulnerable(g))return;'
        assert text.count(anchor)==1
        text=text.replace(anchor,anchor+'''if(g.phase()==2){
         int age=activeTicks[2];
         if(age==840||age==1005){String k=age==840?"forge":"meteors";s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmend special "+k);
          check(r.bossTick()!=w.getGameTime()&&CalderaDuel.start==r.bossTick(),"admin special clock");
          System.out.println("LAB_COMMAND_CLOCK "+k+" serial="+CalderaDuel.serial+" valid=true delta="+(w.getGameTime()-r.bossTick()));}
         if(age==1125){int launched=0;for(var shot:CalderaDuel.missiles)if(shot!=null&&shot.launched)launched++;
          check(launched==3,"admin did not launch all three "+launched);System.out.println("LAB_COMMAND_METEORS threeLaunched=true serial="+CalderaDuel.serial);}
        }''')
    # Actual alive, visible, tracked guardian must persist through the scripted death,
    # not just an independently running gate timer or a completed command message.
    anchor='var actor=r.bossMob();'
    assert text.count(anchor)==1
    text=text.replace(anchor,anchor+'''if(r.phase()==EventPhase.BOSS_FINISH){
     final int elapsed=400-(int)((Number)field(r,"phaseTicks")).longValue();
     if(elapsed>=0&&elapsed<=390&&elapsed%30==0){
      var finish=r.bossMob();check(finish!=null&&finish.isAlive()&&!finish.isInvisible()&&finish.cast()==16,
          "death clip lost live visible subject at "+elapsed);
      var pkt=(me.copimine.fabric.SealVictoryFrame)field(field(r,"presentation"),"victory");
      check(pkt!=null&&pkt.bossId()==finish.getId(),"target missing from victory presentation");
      System.out.println("R121_DEATH_SUBJECT age="+elapsed+" entity="+finish.getId()+" visible=true actualClip="+finish.cast()+" feet="+finish.position());}}''')
    if os.environ.get("REVIEW_GRADED_SCENE")=="1":
        entry="if(stage==6){"
        assert text.count(entry)==1
        text=text.replace("int vaultTicks;","long sceneStart=-1; boolean sceneEnded; int roofChanges,lastRoof=-1; java.util.List<ArenaPhaseBridge.Cell> ceiling; int vaultTicks;")
        proof="""var sd=(SealSceneDirector)field(r,"sealScene");
          if(sd.running()){
            if(sceneStart<0){sceneStart=w.getGameTime()-Math.round(sd.age()*1.5);
              ceiling=ArenaPhaseBridge.load(r.dir().resolve("arena-phase-bridge"),r.arena()).cells().stream().filter(c->c.pos().getY()==112).toList();check(ceiling.size()==4761,"small physical roof identity");}
            if(w.getGameTime()%15==0){int left=0;for(var c:ceiling){var block=w.getBlockState(c.pos());if(block.equals(c.before()))left++;else check(block.isAir(),"unsigned roof drift");}
              if(left!=lastRoof){check(lastRoof<0||left<lastRoof,"roof regenerated mid-scene");lastRoof=left;roofChanges++;System.out.println("R121_ROOF_STEP authored="+sd.age()+" actual="+(w.getGameTime()-sceneStart)+" left="+left);}}
          }else if(sceneStart>=0&&!sceneEnded){
             sceneEnded=true;long elapsed=w.getGameTime()-sceneStart;check(elapsed>=1364&&elapsed<=1370,"wrong reference duration "+elapsed);
             check(lastRoof==0&&roofChanges>=8,"not a real sequential roof removal "+lastRoof+"/"+roofChanges);
             System.out.println("R121_SCENE_REAL_PASS elapsed="+elapsed+" lastSmallRoof="+lastRoof+" stages="+roofChanges);
          }"""
        if os.environ.get("REVIEW_CRASH_WALL")=="1":proof+=wt.HOOK
        text=text.replace(entry,entry+proof)
    if os.environ.get("REVIEW_CRASH_WALL")=="1" or os.environ.get("REVIEW_ALTERNATE_GRIP")=="1":
        anchor='check(t<73000,'
        assert text.count(anchor)==1
        text=text.replace(anchor,(wt.COLD if os.environ.get("REVIEW_CRASH_WALL")=="1" else '')+wt.THROW+anchor)
        text=text.replace('int vaultTicks;','boolean verifiedThrows;int vaultTicks;')
    marker="if(!r.bossVulnerable(g))return;"
    assert text.count(marker)==1
    vals="""if((phaseMask & (1<<g.phase()))==0){
      var skill=java.util.Arrays.stream(GuardianDirector.Skill.values()).filter(GuardianDirector.Skill::physical).findFirst().orElseThrow();
      boolean early=g.phase()<2;
      check(Math.abs(EarlyCombat.outgoing(8,g)-(early?12:8))<.000001,"outgoing");
      check(Math.abs(EarlyCombat.walk(g,1)-CalderaDuel.walk(g,1)*(early?1.2:1))<.000001,"walk");
      check(EarlyCombat.ticks(skill)==(early?Math.max(1,(int)Math.round(skill.ticks/1.2)):skill.ticks),"duration");
      check(EarlyCombat.impact(skill)==(early?Math.max(1,(int)Math.round(skill.impact/1.2)):skill.impact),"impact");
      for(var special:GuardianDirector.Skill.values())if(!special.physical())
         check(EarlyCombat.ticks(special)==special.ticks&&EarlyCombat.impact(special)==special.impact,"nonphysical timing changed");
      long baseRec=GuardianCadence.recover(180,100,g.phase()), baseMagic=GuardianCadence.magic(220,100,g.phase());
      check(EarlyCombat.recover(180,100,g.phase())==(early?100+Math.round((baseRec-100)/1.2):baseRec),"recover");
      check(EarlyCombat.magic(220,100,g.phase())==(early?100+Math.round((baseMagic-100)/1.2):baseMagic),"magic");
      check(EarlyCombat.recover(9999,100,g.phase())==9999&&EarlyCombat.magic(9999,100,g.phase())==9999,"sentinel");
      phaseMask |= 1<<g.phase();System.out.println("R121_VERIFIED_PHASE "+g.phase()+" damage="+EarlyCombat.outgoing(8,g)+" physicalTicks="+EarlyCombat.ticks(skill)+" of "+skill.ticks);
    }"""
    probe="""if(g.phase()==2 && t%80==0 && activeTicks[2]>560){
       var plan=(FurnaceLease.Plan)field(FurnaceLease.class,"plan");
       if(plan!=null){
         var delayed=(java.util.BitSet)field(FurnaceLease.class,"delayed");
         for(int n=delayed.nextSetBit(0),j=0;n>=0&&j<8;n=delayed.nextSetBit(n+1),j++){
           var cell=plan.rows().get(n);var pos=cell.pos();
           var blockers=w.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,new AABB(pos),x->x.isAlive()&&!x.isSpectator())
             .stream().map(x->x.getType().toString()).distinct().toList();
           String sig=pos.toShortString()+"/"+w.getBlockState(pos)+"/"+blockers;
           if(debugStates.add(sig))System.out.println("R121_FURNACE_DELAY cell="+pos.toShortString()+" prior="+cell.prior()+" actual="+w.getBlockState(pos)+" intended="+cell.hot()+" alive="+blockers);
         }
       }
    }"""
    assert text.count("int vaultTicks;")==1
    (dest/"CmEndTrial115.java").write_text(text.replace("int vaultTicks;","final Set<String> debugStates=new HashSet<>(); int vaultTicks,phaseMask;").replace(key,repl).replace(marker,marker+vals+probe),encoding="utf-8")
    subprocess.run([sys.executable,str(dest/"run_cmend115.py")],check=True)
