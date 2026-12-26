package me.copimine.fabric.event;
import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.core.registries.BuiltInRegistries;import net.minecraft.resources.Identifier;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.world.level.block.state.properties.BlockStateProperties;
/** A relative architectural template, NEVER a permission to alter a world. Only a separate, explicit per-world
 * CAS survey supplies prior values/positions, and the durable furnace lease enforces those values at runtime. */
final class CalderaBlueprint{
 static final String SHA="32cdb80d736f57400d30602f60ce0e0fca0e2825f86f25a42912a8f917f3a18b";
 static final int LOW=0,HIGH=24;static final String ID="forge-square-2";private static String[] template;
 static int src(int x,int y,int z){return ((y+1)*53+z+26)*53+x+26;}
 static String[] source()throws IOException{if(template!=null)return template;try(var stream=CalderaBlueprint.class.getResourceAsStream("/assets/copimine/templates/forge-square-volume.tsv")){if(stream==null)throw new IOException("missing caldera template");byte[] b=stream.readNBytes(450001);if(b.length>450000||!ArenaPhaseBridge.sha(b).equals(SHA))throw new IOException("caldera template integrity");String[] a=new String[26*53*53];for(var l:new String(b,StandardCharsets.UTF_8).split("\n")){if(l.isBlank()||l.startsWith("#"))continue;var rs=l.split("\t");int y=Integer.parseInt(rs[0]),z=Integer.parseInt(rs[1]),x0=Integer.parseInt(rs[2]),x1=Integer.parseInt(rs[3]);for(int x=x0;x<=x1;x++)a[src(x,y,z)]=rs[4];}template=a;return a;}}
 static BlockState mat(String key){return switch(key){case "caldera_lava"->CalderaMaterials.LAVA.defaultBlockState();case "caldera_fall"->CalderaMaterials.FALL.defaultBlockState();case "caldera_fire"->CalderaMaterials.FLAME.defaultBlockState();case "light12","light13"->Blocks.LIGHT.defaultBlockState().setValue(BlockStateProperties.LEVEL,key.endsWith("13")?13:12);default->BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(key)).defaultBlockState();};}
 static boolean transmitting(String s){return s==null||s.startsWith("light")||"caldera_fire".equals(s);}
 static final int[][] D={{0,1,0},{0,-1,0},{1,0,0},{-1,0,0},{0,0,1},{0,0,-1}};
 static final Map<Integer,Map<BlockPos,BlockState>> byRadius=new HashMap<>();
 static Map<BlockPos,BlockState> surface(int r)throws IOException{var existing=byRadius.get(r);if(existing!=null)return existing;if(r<20||r>48)throw new IOException("Caldera A supports 40–96 block arenas; no automatic fit outside that range");
  var vol=source();int width=2*r+1,h=HIGH+1,n=width*width*h;String[] map=new String[n];Map<String,BlockState> palette=new HashMap<>();for(int y=0;y<h;y++)for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++){int xx=Math.clamp((int)Math.round(x*26./r),-26,26),zz=Math.clamp((int)Math.round(z*26./r),-26,26);var s=vol[src(xx,y,zz)];if(y==0&&transmitting(s))s=vol[src(xx,-1,zz)];if(y==0&&(s==null||s.startsWith("light")))s="blackstone";map[(y*width+z+r)*width+x+r]=s;}
  BitSet reach=new BitSet(n),shown=new BitSet(n);int[] queue=new int[n];int first=(3*width+r)*width+r;queue[0]=first;reach.set(first);int read=0,end=1;
  while(read<end){int k=queue[read++],x=k%width-r,z=(k/width)%width-r,y=k/(width*width);
   if(map[k]!=null)shown.set(k);for(var v:D){int nx=x+v[0],ny=y+v[1],nz=z+v[2];if(nx<-r||nx>r||nz<-r||nz>r||ny<0||ny>=h)continue;int j=(ny*width+nz+r)*width+nx+r;if(reach.get(j))continue;reach.set(j);if(transmitting(map[j]))queue[end++]=j;else shown.set(j);}}
  Map<BlockPos,BlockState> out=new TreeMap<>(Comparator.comparingLong(BlockPos::asLong));for(int k=shown.nextSetBit(0);k>=0;k=shown.nextSetBit(k+1)){String name=map[k];if(name==null)continue;int x=k%width-r,z=(k/width)%width-r,y=k/(width*width);BlockState state=palette.computeIfAbsent(name,CalderaBlueprint::mat);
   // Fire veneers remain outside 14 blocks; keep the central combat deck open even on the smallest template.
   if(y==0||y>=6||Math.max(Math.abs(x),Math.abs(z))>=.60*r||state.is(Blocks.LIGHT)||state.is(CalderaMaterials.FLAME))out.put(new BlockPos(x,y,z),state);}
  var m=Collections.unmodifiableMap(out);byRadius.put(r,m);return m;}
 static BlockPos base(ArenaConfig a){return new BlockPos((int)Math.floor(a.x()),(int)Math.floor(a.y())-1,(int)Math.floor(a.z()));}
 static int beat(BlockPos p,int r){double rr=Math.max(Math.abs(p.getX()),Math.abs(p.getZ()));int y=p.getY();return Math.clamp((int)(y==0?195+6.6*rr:y<6?283+3*rr:y<14?337+4*y+.8*rr:412+4*y+2*rr),190,650);}
 static boolean priorAllowed(BlockState s){return s.isAir()||s.is(Blocks.LIGHT)||ArenaPhaseBridge.material(s)||s.is(Blocks.SMOOTH_STONE)||s.is(Blocks.POLISHED_BASALT)||s.is(Blocks.PEARLESCENT_FROGLIGHT)||s.is(Blocks.CRYING_OBSIDIAN)||s.is(Blocks.BLACKSTONE)||s.is(Blocks.BASALT)||s.is(Blocks.DEEPSLATE)||s.is(Blocks.COBBLED_DEEPSLATE)||s.is(Blocks.TUFF)||s.is(Blocks.MAGMA_BLOCK)||s.is(Blocks.SMOOTH_BASALT);}
}
