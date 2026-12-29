package me.copimine.fabric.brew;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A sleeve is authenticated by a real inner appliance plus material on three or more faces,
 * not by a radius around a matching texture. Each sleeve is a short, face-connected envelope.
 * Plain room walls, chests and detached windows are never transfer nodes. */
public final class ModuleCasings {
    private ModuleCasings(){}
    public record Skin(BlockPos core,int kind,Set<BlockPos> casing,Map<BlockPos,Direction> windows,StillCircuit.Port hatch){}
    public static boolean metal(BlockState s){String p=BrewGraph.blockPath(s);return s.is(Blocks.IRON_BLOCK)||s.is(Blocks.RAW_COPPER_BLOCK)
        ||p.endsWith("copper")||p.endsWith("copper_block")||p.endsWith("cut_copper")||p.endsWith("chiseled_copper")||p.endsWith("copper_grate");}
    /** Any solid casing wall block where a barometer, gauge, or steam relief valve can be mounted. */
    public static boolean instrumentSurface(BlockState s){
        if(s==null||s.isAir()||BrewGraph.isSightGlass(s))return false;
        return panel(s)||BrewGraph.isCollarBlock(s)||BrewGraph.isStrongShell(s)||BrewGraph.isCaskBlock(s)||BrewGraph.isCauldron(s);
    }
    static boolean part(BlockState s){return metal(s)||BrewGraph.isSightGlass(s);}
    static int kind(BlockState s){if(BrewGraph.isBarrel(s))return BrewGraph.OUT_BARREL;if(BrewGraph.isPowderTray(s))return BrewGraph.OUT_POWDER;
        if(BrewGraph.isPressBlock(s))return BrewGraph.OUT_PRESS;if(BrewGraph.isRackBlock(s))return BrewGraph.OUT_RACK;return 0;}
    static Set<BlockPos> boot(Level w,BlockPos core){Set<BlockPos> touching=new LinkedHashSet<>();for(var d:Direction.values()){var p=core.relative(d);if(w.hasChunkAt(p)&&part(w.getBlockState(p)))touching.add(p);}return touching;}
    public static Skin around(Level w,BlockPos core,int kind){if(core==null||!w.hasChunkAt(core))return null;
        var extended=envelope(w,List.of(core));if(!extended.isEmpty())return shape(w,core,kind,extended);
        var faces=boot(w,core);if(faces.size()<3||!faces.stream().anyMatch(p->metal(w.getBlockState(p))))return null;
        // Fill only the immediately adjacent 3x3x3 sleeve. An adjoining room wall cannot carry a product onward.
        Set<BlockPos> seen=new LinkedHashSet<>(faces);ArrayDeque<BlockPos> q=new ArrayDeque<>(faces);
        while(!q.isEmpty()){BlockPos a=q.removeFirst();for(var d:Direction.values()){BlockPos p=a.relative(d);
            if(p.equals(core)||seen.contains(p)||Math.abs(p.getX()-core.getX())>1||Math.abs(p.getZ()-core.getZ())>1||Math.abs(p.getY()-core.getY())>1||!w.hasChunkAt(p))continue;
            if(part(w.getBlockState(p))){seen.add(p);q.add(p);}}}
        // A shared bridge between two cores must be real pipe, not a common wall or a fake aperture.
        Set<BlockPos> casing=new LinkedHashSet<>();for(BlockPos p:seen){boolean mixed=false;for(var d:Direction.values()){var a=p.relative(d);if(a.equals(core)||!w.hasChunkAt(a))continue;
            var s=w.getBlockState(a);if((kind(s)>0||BrewGraph.isCauldron(s))&&boot(w,a).size()>=3){mixed=true;break;}}if(!mixed)casing.add(p);}
        if(casing.stream().filter(faces::contains).count()<3)return null;
        return shape(w,core,kind,casing);
    }
    // A hollow metal/masonry cabinet can stand off from its machine by arbitrary clearance (up to 4 blocks
    // horizontally, 5 blocks above, 2 below). All six physical faces must exist, a real hatch and
    // glass must be present, and no second appliance may be enclosed. Ray-pruned for O(1) rejection.
    private static final int MAX_H_STANDOFF = 4;
    private static final int MAX_UP_STANDOFF = 5;
    private static final int MAX_DOWN_STANDOFF = 2;
    private static final int MAX_HULL_BLOCKS = 420;

    private static int[] rayPlanes(Level w, int cx, int cy, int cz, int sx, int sy, int sz, int start, int maxOff, boolean allowHeatBase) {
        int[] out = new int[2];
        int count = 0;
        for (int off = 1; off <= maxOff && count < 2; off++) {
            int coord = start + (sx + sy + sz) * off;
            int px = sx != 0 ? coord : cx;
            int py = sy != 0 ? coord : cy;
            int pz = sz != 0 ? coord : cz;
            var p = new BlockPos(px, py, pz);
            if (!w.hasChunkAt(p)) break;
            var st = w.getBlockState(p);
            boolean hit = panel(st) || (allowHeatBase && (BrewGraph.isHeatBlock(st) || BrewGraph.isFurnaceBlock(st)));
            if (hit) out[count++] = coord;
        }
        return count == out.length ? out : Arrays.copyOf(out, count);
    }

    public static Set<BlockPos> envelope(Level w,Collection<BlockPos> elements){
        if(elements.isEmpty())return Set.of();Set<BlockPos> core=new HashSet<>(elements);
        int x0=99999999,x1=-x0,y0=x0,y1=-x0,z0=x0,z1=-x0;
        for(var p:core){x0=Math.min(x0,p.getX());x1=Math.max(x1,p.getX());y0=Math.min(y0,p.getY());y1=Math.max(y1,p.getY());z0=Math.min(z0,p.getZ());z1=Math.max(z1,p.getZ());}
        if(x1-x0>4||z1-z0>4||y1!=y0)return Set.of();int cx=(x0+x1)>>1,cz=(z0+z1)>>1,cy=y0;
        int[] axs = rayPlanes(w, cx, cy, cz, -1, 0, 0, x0, MAX_H_STANDOFF, false);
        int[] bxs = rayPlanes(w, cx, cy, cz,  1, 0, 0, x1, MAX_H_STANDOFF, false);
        int[] azs = rayPlanes(w, cx, cy, cz,  0, 0,-1, z0, MAX_H_STANDOFF, false);
        int[] bzs = rayPlanes(w, cx, cy, cz,  0, 0, 1, z1, MAX_H_STANDOFF, false);
        int[] ays = rayPlanes(w, cx, cy, cz,  0,-1, 0, y0, MAX_DOWN_STANDOFF, true);
        int[] bys = rayPlanes(w, cx, cy, cz,  0, 1, 0, y1, MAX_UP_STANDOFF, false);
        if (axs.length == 0 || bxs.length == 0 || azs.length == 0 || bzs.length == 0 || ays.length == 0 || bys.length == 0) return Set.of();
        for (int ax : axs) for (int bx : bxs) for (int az : azs) for (int bz : bzs) for (int ay : ays) for (int by : bys) {
            int dx = bx - ax + 1, dy = by - ay + 1, dz = bz - az + 1;
            if (dx > 13 || dz > 13 || dy > 11) continue;
            int surface = dx * dy * dz - Math.max(0, dx - 2) * Math.max(0, dy - 2) * Math.max(0, dz - 2);
            if (surface > MAX_HULL_BLOCKS) continue;
            boolean ok=true,hatch=false,glass=false,hasMetal=false;Set<BlockPos> hull=new LinkedHashSet<>();
            for(int y=ay;y<=by&&ok;y++)for(int x=ax;x<=bx&&ok;x++)for(int z=az;z<=bz;z++){
                var p=new BlockPos(x,y,z);if(!w.hasChunkAt(p)){ok=false;break;}var st=w.getBlockState(p);
                boolean skin=x==ax||x==bx||y==ay||y==by||z==az||z==bz;
                if(skin){if(!panel(st)){if(y==ay&&core.contains(p.above())&&(BrewGraph.isHeatBlock(st)||BrewGraph.isFurnaceBlock(st)))continue;ok=false;break;}
                    // R107: include ALL validated casing wall blocks (metal, deepslate/blackstone masonry, obsidian, glass)
                    // so barometers, gauges, and steam relief valves mounted anywhere on the casing always work!
                    hull.add(p);
                    hasMetal|=metal(st);
                    hatch|=BrewGraph.blockPath(st).contains("chiseled_copper");glass|=BrewGraph.isSightGlass(st);}
                else if(!core.contains(p)&&(BrewGraph.isCauldron(st)||BrewGraph.isBarrel(st)||BrewGraph.isPressBlock(st)||BrewGraph.isPowderTray(st))){ok=false;break;}
            }
            if(ok&&hasMetal&&hatch&&glass)return Set.copyOf(hull);
        }return Set.of();
    }
    static boolean panel(BlockState st){return part(st)||BrewGraph.isSculptedMasonry(st)||st.is(Blocks.POLISHED_DEEPSLATE)||st.is(Blocks.OBSIDIAN);}
    static Skin shape(Level w,BlockPos core,int kind,Set<BlockPos> casing){
        Map<BlockPos,Direction>windows=new HashMap<>();StillCircuit.Port hatch=null;int best=Integer.MAX_VALUE;
        for(var p:new TreeSet<>(casing)){var state=w.getBlockState(p);
            for(Direction d:Direction.values()){if(d==Direction.DOWN)continue;var outside=p.relative(d);if(outside.equals(core)||casing.contains(outside)||!w.hasChunkAt(outside))continue;
                if(!w.getBlockState(outside).getCollisionShape(w,outside).isEmpty())continue;
                var delta=p.subtract(core);int dot=delta.getX()*d.getStepX()+delta.getY()*d.getStepY()+delta.getZ()*d.getStepZ();if(dot<=0)continue;
                if(BrewGraph.isSightGlass(state)){windows.putIfAbsent(p,d);continue;}
                int score=(BrewGraph.blockPath(state).contains("chiseled_copper")?0:10000)+(d.getAxis().isVertical()?1000:0)+100*core.distManhattan(p)+d.get3DDataValue();
                if(score<best||score==best&&hatch!=null&&p.compareTo(hatch.pos())<0){best=score;hatch=new StillCircuit.Port(p,d);}
            }}
        return new Skin(core.immutable(),kind,Set.copyOf(casing),Map.copyOf(windows),hatch);
    }
    /** Called only while a genuine pipe is being scanned. No remote chunk loads; memoized per scan. */
    static final class Scan {
        final Level w;final Set<BlockPos> vats;final Map<BlockPos,Optional<Skin>> at=new HashMap<>(),cores=new HashMap<>();
        Scan(Level w,Collection<BlockPos> vats){this.w=w;this.vats=new HashSet<>(vats);}
        Skin touching(BlockPos p){if(!w.hasChunkAt(p)||!metal(w.getBlockState(p)))return null;var old=at.get(p);if(old!=null)return old.orElse(null);
            Skin found=null;
            for(int range : new int[]{2, MAX_H_STANDOFF}){
                int yMin = range == 2 ? -2 : -MAX_UP_STANDOFF;
                int yMax = range == 2 ? 2 : MAX_DOWN_STANDOFF;
                for(int dx=-range;dx<=range;dx++)for(int dy=yMin;dy<=yMax;dy++)for(int dz=-range;dz<=range;dz++){
                    if(range>2 && Math.abs(dx)<=2 && Math.abs(dz)<=2 && dy>=-2 && dy<=2)continue;
                    var c=p.offset(dx,dy,dz);if(vats.contains(c)||!w.hasChunkAt(c))continue;
                    var cs=w.getBlockState(c);int k=kind(cs);if(k==0)continue;var shape=cores.computeIfAbsent(c,x->Optional.ofNullable(around(w,c,k))).orElse(null);
                    if(shape!=null&&shape.casing().contains(p)){if(found!=null&&!found.core().equals(c)){at.put(p,Optional.empty());return null;}found=shape;}}
                if(found!=null)break;
            }
            at.put(p,Optional.ofNullable(found));return found;}
    }
    public static List<Skin> views(Level w,Map<Integer,BlockPos> stages){var result=new ArrayList<Skin>();stages.forEach((k,p)->{var s=around(w,p,kind(w.getBlockState(p)));if(s!=null)result.add(s);});return List.copyOf(result);}
}
