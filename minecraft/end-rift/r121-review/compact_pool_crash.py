"""A genuine first wall-tear, no meteor aftermath, hard process halt during the physical pool."""
def apply(s,runner):
 a='var w=s.overworld();var r=RiftService.get();int t=s.getTickCount();'
 assert s.count(a)==1
 lab="""if("2".equals(System.getenv("REVIEW_POOL_CRASH"))){
 if(t!=120&&t!=420&&t!=600)return;
 var cells=Files.readAllLines(Path.of("pool-grid-before.tsv"));int grid=0,leasedFloor=0;for(var row:cells){var a=row.split(" ");var p=new BlockPos(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]));var bs=w.getBlockState(p);var key=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bs.getBlock()).toString();
 if("minecraft:lava".equals(key)||"minecraft:magma_block".equals(key)||"copimine:meteoric_lava_pool".equals(key)){if(!key.equals(a[3])){check(t!=600&&FurnaceLease.owned(w,p),"unleased native lava/magma left after crash "+p+" "+key+" original="+a[3]);leasedFloor++;}}grid++;}
 var proof=Files.readAllLines(Path.of("pool-peak.tsv"));for(var row:proof){var a=row.split(" ");var p=new BlockPos(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2]));check(w.getBlockState(p).isAir(),"original pool air did not return "+p);}
 check(!Files.exists(w.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/copimine-caldera/active-pool.wal")),"WAL not cleaned");
 check(CalderaLakes.owned.isEmpty(),"WAL adoption retained coordinates");System.out.println("EDGE_POOL_COLD tick="+t+" changedCellsRestored="+proof.size()+" surveyedCells="+grid+" retainedPhaseFloor="+leasedFloor);
 if(t==420){f.w=w;q=signedPeer(s,"RouteTester108",new Vec3(2048.5,72,2062.5));s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"op RouteTester108");s.getCommands().performPrefixedCommand(q.p.createCommandSourceStack(),"cmend core delete");check(!r.active()&&r.phase()==EventPhase.UNCONFIGURED,"fixture event cleanup command rejected");}if(t>=600){done=true;s.halt(false);}return;}
 if(!Files.exists(Path.of("pool-grid-before.tsv"))&&stage==0){
 try(var fp=Files.newBufferedWriter(Path.of("pool-grid-before.tsv"))){for(int x=2006;x<=2090;x++)for(int z=2006;z<=2090;z++)for(int y=68;y<=83;y++){
 var p=new BlockPos(x,y,z);var bs=w.getBlockState(p);String key=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(bs.getBlock()).toString();fp.write(x+" "+y+" "+z+" "+key);fp.newLine();}}
 }
 if(KilnFlood.plan!=null&&ForgeChains.serial==1&&LongKiln.live(0)){
 // Freeze ONLY the next special selector in this disposable fixture. Normal attacks keep running.
 CalderaDuel.ready=r.bossTick()+12000;
 long age=w.getGameTime()-LongKiln.from[0];if("1".equals(System.getenv("REVIEW_REQUIRE_OPPOSITE"))&&LongKiln.live(1)){check((ForgeChains.faces[0]+2)%4==ForgeChains.faces[1]&&ForgeChains.seats[0]!=null&&ForgeChains.seats[1]!=null,"the two sources are not opposite");}
 if(age>=1140){int l=0,m=0;var plan=KilnFlood.plan;var g0=plan.grid();var positions=new java.util.HashSet<BlockPos>();int foreign=0;
 var list=new java.util.ArrayList<String>();for(var pos:CalderaLakes.owned.keySet()){check(positions.add(pos),"duplicate");var b=w.getBlockState(pos);if(b.is(net.minecraft.world.level.block.Blocks.LAVA)&&b.getFluidState().isSource())l++;else if(b.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK))m++;else throw new AssertionError("not native pool "+pos);int i=g0.at(pos.getX(),pos.getZ());check(i>=0&&!plan.safe().get(i)&&plan.legal().get(i)&&!g0.underCore(i),"escaped floor "+pos);if(!KilnFlood.covered.contains(pos))foreign++;list.add(pos.getX()+" "+pos.getY()+" "+pos.getZ());}
 check(positions.size()==l+m&&foreign==0&&CalderaDuel.serial==1&&LongKiln.sawSwing,"not an isolated active first attack");
 var original=Files.readAllLines(Path.of("pool-grid-before.tsv"));var origin=new java.util.HashMap<String,String>();for(var row:original){int h=row.lastIndexOf(' ');origin.put(row.substring(0,h),row.substring(h+1));}
 int runes=0;for(var row:list){var old=origin.get(row);if("minecraft:heavy_weighted_pressure_plate".equals(old)){runes++;continue;}check("minecraft:air".equals(old),"not original air or earlier rune "+row+" "+old);}
 Files.write(Path.of("pool-peak.tsv"),list);s.saveEverything(true,true,true);System.out.println("EDGE_POOL_HARD_EXIT lava="+l+" magma="+m+" unique="+positions.size()+" legal="+plan.legal().cardinality()+" safe="+plan.safe().cardinality()+" earlierRunes="+runes+" elapsed="+age+" independentAttack="+LongKiln.sawSwing);System.out.flush();Runtime.getRuntime().halt(94);}}
 """
 s=s.replace(a,a+lab)
 a='assert rc == 0, f"Server exited with {rc}"'
 runner=runner.replace(a,'assert rc==94 and "EDGE_POOL_HARD_EXIT" in log and "MAP_NATIVE FAIL" not in log and "CALDERA_CAST kind=METEORS" not in log, log[-5000:]\nwal=trial/"CopiMine/data/copimine-caldera/active-pool.wal"\nassert wal.is_file() and (trial/"pool-peak.tsv").is_file()\nwitness=(trial/"pool-peak.tsv").read_text().splitlines();rows=wal.read_text().splitlines();assert len(witness)==len(rows)-1 and len(set(witness))==len(witness)\nenv["REVIEW_POOL_CRASH"]="2"\ncold=trial/"pool-recovery.log"\nwith cold.open("wb") as fp:\n p2=subprocess.Popen(cmd,stdout=fp,stderr=subprocess.STDOUT,cwd=trial,env=env,stdin=subprocess.PIPE)\n try:rc2=p2.wait(timeout=200)\n except subprocess.TimeoutExpired:p2.terminate();p2.wait(timeout=20);raise\ntxt=cold.read_text(encoding="utf8",errors="replace")\nassert rc2==0 and "EDGE_POOL_COLD tick=120" in txt and "EDGE_POOL_COLD tick=420" in txt and "EDGE_POOL_COLD tick=600" in txt and "MAP_NATIVE FAIL" not in txt and not wal.exists(),txt[-5000:]\nfor l in log.splitlines():\n if "EDGE_POOL_HARD_EXIT" in l:print(l)\nfor l in txt.splitlines():\n if "EDGE_POOL_COLD" in l:print(l)\nprint("NATIVE_POOL_CRASH_PASS",trial);sys.exit(0)\n'+a)
 return s,runner
