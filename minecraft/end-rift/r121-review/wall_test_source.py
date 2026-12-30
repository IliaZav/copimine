"""Fixture-only source extensions. Never injected into the game JAR."""
RUNNER='''if os.environ.get("REVIEW_CRASH_WALL")=="1":
 assert rc==91 and "R121_WALL_HARD_EXIT" in log
 wal=trial/"config/copimine/phase-three-furnace/transition-wall-fall-v1.wal"
 assert wal.is_file() and (trial/"wall-witness.tsv").is_file()
 cold=trial/"wall-recovery.log";env["REVIEW_CRASH_WALL"]="2"
 with cold.open("wb") as fp:
  p2=subprocess.Popen(cmd,stdout=fp,stderr=subprocess.STDOUT,cwd=trial,env=env,stdin=subprocess.PIPE)
  try:rc2=p2.wait(timeout=180)
  except subprocess.TimeoutExpired:p2.terminate();p2.wait(timeout=20);raise
 s=cold.read_text(encoding="utf-8",errors="replace")
 assert rc2==0 and "R121_WALL_COLD_RESTORED" in s and "MAP_NATIVE FAIL" not in s and not wal.exists(),cold
 print("WALL_COLD_RECOVERY PASS original template state, geometry and WAL integrity");sys.exit(0)
'''
HOOK='''var wall=WallFall.live;if(wall!=null&&wall.at>0&&wall.at<wall.order.size()&&"1".equals(System.getenv("REVIEW_CRASH_WALL"))){
   var obs=new java.util.ArrayList<String>();int restored=0,hot=0;
   for(var c:wall.order){var wp=c.pos();if(w.getBlockState(wp).equals(c.prior()))restored++;if(w.getBlockState(wp).equals(c.hot()))hot++;
     obs.add(wp.getX()+" "+wp.getY()+" "+wp.getZ());}
   check(hot>0&&restored>0&&hot+restored==obs.size(),"mid-collapse real world mismatch");
   Files.write(Path.of("wall-witness.tsv"),obs);s.saveEverything(true,true,true);
   System.out.println("R121_WALL_HARD_EXIT hot="+hot+" restored="+restored);System.out.flush();Runtime.getRuntime().halt(91);
 }'''
COLD='''if("2".equals(System.getenv("REVIEW_CRASH_WALL"))){
   if(t<100)return;
   var obs=Files.readAllLines(Path.of("wall-witness.tsv"));check(obs.size()>1000,"missing witness");
   for(String line:obs){var xyz=line.split(" ");var p=new BlockPos(Integer.parseInt(xyz[0]),Integer.parseInt(xyz[1]),Integer.parseInt(xyz[2]));
     check(w.getBlockState(p).isAir(),"wrong protected original after cold wake "+p);}
   check(!Files.exists(FurnaceLease.dir(r).resolve(WallFall.FILE)),"WAL still present");
   System.out.println("R121_WALL_COLD_RESTORED count="+obs.size());done=true;s.halt(false);return;
 }'''
THROW='''if(!verifiedThrows){
   verifiedThrows=true;
   var start=new Vec3(0,72,0);var box=new AABB(-.3,72,-.3,.3,73.8,.3);var axis=new Vec3(24,0,0);
   final class Safe implements LastSealTerrain.ThrowSpace{
    final boolean sealed;Safe(boolean s){sealed=s;}
    public boolean available(AABB v){return true;} public boolean free(AABB b){
     if(b.minY<70)return false;if(sealed)return false;
     return !b.intersects(new AABB(5,70,-.35,6,95,.35));}
    public double landing(double x,double z,double bottom,double top){return 70.;}
   }
   var lane=new Safe(false); for(double h:LastSealTerrain.THROW_RISE)for(double v:LastSealTerrain.THROW_SPEED)
    check(LastSealTerrain.simulate(start,box,new Vec3(v,h,0),lane)==null,"centre obstruction not exercised");
   var ok=PermittedThrows.around(start,box,axis,lane);check(ok!=null&&ok.velocity().z!=0&&ok.distance()>=4,"no safe alternative");
   check(LastSealTerrain.simulate(start,box,ok.velocity(),lane)!=null,"unsafe selected path");
   check(PermittedThrows.around(start,box,axis,new Safe(true))==null,"fully blocked throw accepted");
   System.out.println("R121_ALTERNATE_GRIP_PASS originalStraightBlocked=true permittedSide=true enclosedDenied=true");
 }'''
