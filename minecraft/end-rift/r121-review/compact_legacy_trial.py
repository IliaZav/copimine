"""An isolated three-boot migration test. Only disposable fixture directories are targets."""
def apply(s,runner):
 a='var w=s.overworld();var r=RiftService.get();int t=s.getTickCount();'
 assert s.count(a)==1
 s=s.replace(a,a+'''
 if(Files.isRegularFile(Path.of("review-legacy-mode"))){String mode=Files.readString(Path.of("review-legacy-mode")).trim();if(t<90)return;
 check(r.phase()==EventPhase.RECOVERY_REQUIRED&&r.state()!=null,"legacy save not in recovery "+r.phase());
 if(mode.equals("VI")){check(r.state().wave==6&&r.resumeEmpty(s)==0,"old VI restarted");}
 else {check(r.state().wave==8&&r.state().bossPhase==3&&!ArenaPhaseBridge.canNewAttempt(r)&&!ArenaPhaseBridge.beforeResume(r),"old outer cut accepted");}
 check(r.bossMob()==null,"hydrated wrong arena boss");var box=new AABB(2010,64,2010,2086,112,2086);check(w.getEntitiesOfClass(me.copimine.fabric.RiftMobs.Ram.class,box).isEmpty()&&w.getEntitiesOfClass(me.copimine.fabric.RiftMobs.Tower.class,box).isEmpty(),"old VI award/actors");System.out.println("EDGE_LEGACY_BLOCKED mode="+mode+" phase="+r.phase()+" stateUnchanged=true");done=true;s.halt(false);return;}
 ''')
 a='System.out.println("CMEND_NATURAL_W1 PASS'
 assert s.count(a)==1
 s=s.replace(a,'''if(!Files.exists(Path.of("legacy-VI.properties"))){for(String mode:new String[]{"VI","IV"}){var sample=RunState.fresh(r.state().generation,r.state().roster);sample.wave=mode.equals("VI")?6:8;sample.phase=mode.equals("VI")?"WAVE_6":"BOSS_ACTIVE";sample.bossPhase=mode.equals("VI")?0:3;sample.save(Path.of("legacy-"+mode+".properties").toAbsolutePath());}System.out.println("EDGE_LEGACY_CAPTURE nativeRosterAndSerializer=true");done=true;s.halt(false);return;}
 '''+a)
 a='assert rc == 0, f"Server exited with {rc}"'
 assert runner.count(a)==1
 runner=runner.replace(a,'''assert rc == 0 and "EDGE_LEGACY_CAPTURE" in log and "MAP_NATIVE FAIL" not in log
for mode in ("VI","IV"):
 (trial/"review-legacy-mode").write_text(mode,encoding="utf8")
 shutil.copy2(trial/("legacy-"+mode+".properties"),cfg_dst/"event.properties")
 receipt=cfg_dst/"arena-phase-bridge/phase-bridge-receipt.tsv"
 if mode=="IV":
  sourceReceipt=Path(os.environ["COPIMINE_EVENT_FIXTURE_SOURCE"])/"handoff104j-codex/config/copimine/arena-phase-bridge/phase-bridge-receipt.tsv"
  assert sourceReceipt.is_file() and not receipt.exists()
  shutil.copy2(sourceReceipt,receipt)
 watched=[cfg_dst/"rewards.log",cfg_dst/"pending-rewards.tsv",cfg_dst/"arena.journal",receipt]
 before={p:(p.read_bytes() if p.exists() else None) for p in watched}
 with (trial/("legacy-"+mode+".log")).open("wb") as fp:
  p2=subprocess.Popen(cmd,stdout=fp,stderr=subprocess.STDOUT,cwd=trial,env=env,stdin=subprocess.PIPE)
  try:rc2=p2.wait(timeout=150)
  except subprocess.TimeoutExpired:p2.terminate();p2.wait(timeout=20);raise
 txt=(trial/("legacy-"+mode+".log")).read_text(encoding="utf8",errors="replace")
 assert rc2==0 and ("EDGE_LEGACY_BLOCKED mode="+mode) in txt and "MAP_NATIVE FAIL" not in txt,txt[-4000:]
 assert before=={p:(p.read_bytes() if p.exists() else None) for p in watched},mode
print("NATIVE_LEGACY_VI_AND_OLD_OUTER_IV_PRESERVED",trial);sys.exit(0)
'''+a)
 return s,runner
