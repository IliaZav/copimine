package me.copimine.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.SealSceneFractureFrame;
import me.copimine.fabric.SealSceneFrame;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Decorative client mesh only: it never changes blocks, hitboxes, light, navigation or controls. */
public final class SealArenaRevealRenderer {
    private static final Identifier ATLAS=Identifier.fromNamespaceAndPath("copimine","textures/entity/seal_reveal.png");
    private static final int MAX_BATCHES=8, MAX_PLATES=8, MAX_FACES=1640;
    private static final ArrayList<Burst> bursts=new ArrayList<>(MAX_BATCHES);
    private static ClientLevel visualWorld;
    private static Scene scene;
    private static Decor decor;
    private static long clearedAt=Long.MIN_VALUE, generation, id, sceneTick;
    private static boolean tombstone;
    private record Scene(SealSceneFrame f,long received) {
        double clock(double local){return f.age()+Math.max(0,local-received);}
    }
    private record Decor(List<SealSceneFractureFrame.Anchor> anchors,long received,long tick,Vec3[] floors,long[] checked){}
    private record Candidate(Plate plate,int material,long seed){}
    private record Burst(long tick,long key,long received,Vec3 source,Vec3 center,
                         List<Vec3> targets,SealCollapseDebrisLease<Candidate,SealArenaRevealMesh.Fragment> debris){}
    record Plate(Vec3 center,Vec3 half){}
    private record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color){}
    private SealArenaRevealRenderer(){}

    public static void register(){
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            var level=Minecraft.getInstance().level;
            if(!world(level)||scene==null)return;
            var current=scene;
            double local=SealVictoryRenderer.localClock(ctx.levelState().gameTime,ctx.levelState().worldPartialTicks);
            if(local-current.received>55)return;
            var camera=ctx.levelState().cameraRenderState.pos;
            var solids=new ArrayList<Face>(900);
            var light=new ArrayList<Face>(180);
            SealArenaRevealMesh.Sink sink=(a,b,c,d,material,tint,glowing)->{
                if(solids.size()+light.size()<MAX_FACES)(glowing?light:solids).add(
                        new Face(a.subtract(camera),b.subtract(camera),c.subtract(camera),d.subtract(camera),material,tint));
            };
            bursts.removeIf(b->local-b.received>SealArenaRevealMesh.MAX_BATCH_TICKS);
            if(decor!=null){
                double openness=current.f.mode()==SealSceneFrame.DECOR?1:
                        SealArenaRevealMesh.ease((current.clock(local)-186)/63);
                openness=Math.min(openness,SealArenaRevealMesh.ease((local-decor.received+5)/23));
                double victoryAge=SealVictoryRenderer.age(level,current.f.generation(),local);
                if(victoryAge>=0)openness*=me.copimine.fabric.SealVictoryTimeline.floorDecor(victoryAge);
                if(openness>.01)for(int i=0;i<decor.anchors.size();i++){
                    var a=decor.anchors.get(i);
                    Vec3 anchor=new Vec3(a.x()+.5,a.y()+.5,a.z()+.5);
                    double d=camera.distanceToSqr(anchor);
                    if(d>128*128)continue;
                    var floor=ruinFloor(level,decor,a,anchor,i);
                    if(floor==null)continue; // Actual signed support only; no ruins in a void or missing chunk.
                    double yaw=Math.atan2(floor.z-current.f.arenaZ(),floor.x-current.f.arenaX())+Math.PI*.5;
                    if(floor.y+5.9>=level.getMaxY())continue;
                    long seed=seed(current.f.seed(),a);
                    double individual=openness;
                    if(current.f.mode()==SealSceneFrame.ACTIVE){
                        // Reveal along the actual tear axis, using only existing signed floor samples.
                        double axis=SealSceneMesh.apertureAngle(current.f.seed());
                        double reach=Math.abs((floor.x-current.f.startX())*Math.cos(axis)
                                +(floor.z-current.f.startZ())*Math.sin(axis));
                        double delay=19*Math.min(1,reach/Math.max(1,current.f.radius()));
                        individual=Math.min(individual,SealArenaRevealMesh.ease((current.clock(local)-186-delay)/58));
                    }
                    SealArenaRevealMesh.ruin(sink,new SealArenaRevealMesh.Ruin(floor,yaw,a.material(),seed),individual,detail(d));
                }
            }
            // Signed floor decor has a persistent reservation in the shared scene budget.
            // Within bursts, show the latest receipts first; a stale tail cannot starve the next real peel.
            for(int i=bursts.size()-1;i>=0;i--){
                var b=bursts.get(i);
                double age=local-b.received;
                if(age<0)continue;
                long now=ctx.levelState().gameTime;
                b.debris.advance(now,candidate->sourceClear(level,candidate.plate),
                        candidate->plannedPiece(level,candidate.plate,b.center,candidate.material,candidate.seed));
                for(var target:b.targets){
                    double d=camera.distanceToSqr(target);
                    if(Math.min(d,camera.distanceToSqr(b.source))>172*172)continue;
                    SealArenaRevealMesh.pulse(sink,b.source,target,age,detail(d));
                    if(d<80*80)SealArenaRevealMesh.peelRim(sink,target,b.center,b.key,age,detail(d));
                }
                for(var prepared:b.debris.accepted()){
                    var piece=prepared.piece();
                    double d=camera.distanceToSqr(piece.anchor());
                    if(d>116*116)continue;
                    // The stone yields as soon as the real cell clears. The light can still travel from the roof.
                    double separation=.6+1.15*SealArenaRevealMesh.rand(piece.seed(),3);
                    double elapsed=local-prepared.bornTick()-separation;
                    if(elapsed>=0)SealArenaRevealMesh.fragment(sink,piece,elapsed,detail(d));
                }
            }
            var pose=new PoseStack();
            if(!solids.isEmpty())ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityCutout(ATLAS),
                    (matrix,out)->draw(matrix,out,solids,false));
            if(!light.isEmpty())ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityTranslucentEmissive(ATLAS),
                    (matrix,out)->draw(matrix,out,light,true));
        });
    }

    private static int detail(double d){return d<35*35?2:d<72*72?1:0;}
    private static boolean world(ClientLevel next){
        if(visualWorld!=next){clear();visualWorld=next;}
        return next!=null;
    }
    public static void clear(){
        scene=null;decor=null;bursts.clear();clearedAt=Long.MIN_VALUE;
        generation=id=sceneTick=0;tombstone=false;
    }
    private static boolean acceptsScene(SealSceneFrame f){
        if(f.generation()!=generation)return f.generation()>generation;
        if(f.sceneId()!=id)return f.sceneId()>id;
        return f.tick()>=sceneTick&&(!tombstone||f.tick()>sceneTick)
                &&(scene==null||scene.f.mode()!=SealSceneFrame.DECOR||f.mode()!=SealSceneFrame.ACTIVE);
    }
    public static void scene(SealSceneFrame f){
        var level=Minecraft.getInstance().level;
        if(!world(level)||!acceptsScene(f))return;
        if(f.generation()!=generation||f.sceneId()!=id){
            decor=null;bursts.clear();clearedAt=Long.MIN_VALUE;
        }
        generation=f.generation();id=f.sceneId();sceneTick=f.tick();
        if(f.mode()==SealSceneFrame.CLEAR){
            scene=null;decor=null;bursts.clear();clearedAt=f.tick();tombstone=true;return;
        }
        tombstone=false;
        scene=new Scene(f,level.getGameTime());
    }

    public static void accept(SealSceneFractureFrame f){
        var level=Minecraft.getInstance().level;
        if(!world(level)||scene==null||f.sceneId()!=id||f.generation()!=generation||f.tick()<=clearedAt)return;
        long local=level.getGameTime();
        if(f.mode()==SealSceneFractureFrame.CLEAR){
            if(f.tick()<sceneTick)return;
            bursts.clear();decor=null;clearedAt=f.tick();return;
        }
        if(f.mode()==SealSceneFractureFrame.DECOR){
            if(decor!=null && f.tick()<decor.tick)return;
            if(decor!=null&&decor.anchors.equals(f.anchors())){
                decor=new Decor(decor.anchors,decor.received,f.tick(),decor.floors,decor.checked);
            }else{
                int n=f.anchors().size();
                var checked=new long[n];
                Arrays.fill(checked,Long.MIN_VALUE);
                decor=new Decor(f.anchors(),local,f.tick(),new Vec3[n],checked);
            }
            return;
        }
        // Fabric connection orders messages, but deduplicate actual anchors in the same journal tick.
        if(f.tick()+50<sceneTick)return;
        long key=seed(scene.f.seed(),f.anchors().getFirst());
        if(bursts.stream().anyMatch(b->b.tick==f.tick()&&b.key==key))return;
        var source=new Vec3(f.originX(),f.originY(),f.originZ());
        if(source.y<=level.getMinY()||source.y>=level.getMaxY()-.30)return;
        var center=new Vec3(scene.f.arenaX(),scene.f.arenaY(),scene.f.arenaZ());
        var valid=f.anchors().stream().filter(a->!level.isOutsideBuildHeight(a.y()))
                .sorted(Comparator.comparingInt(SealSceneFractureFrame.Anchor::y)
                        .thenComparingInt(SealSceneFractureFrame.Anchor::x).thenComparingInt(SealSceneFractureFrame.Anchor::z)).toList();
        if(valid.isEmpty())return;
        var representatives=representatives(valid,center);
        var samples=new ArrayList<>(representatives);
        int n=Math.min(MAX_PLATES,valid.size());
        for(int i=0;i<n&&samples.size()<n;i++){
            var a=valid.get((i*(valid.size()-1))/Math.max(1,n-1));
            if(!samples.contains(a))samples.add(a);
        }
        for(var a:valid)if(!samples.contains(a))samples.add(a);
        var queue=new ArrayList<Candidate>(MAX_PLATES*2);
        var used=new HashSet<SealSceneFractureFrame.Anchor>();
        for(var a:samples){
            if(queue.size()>=MAX_PLATES*2)break;
            if(used.contains(a))continue;
            queue.add(new Candidate(plate(a,valid,used),a.material(),seed(scene.f.seed(),a)));
        }
        var lease=new SealCollapseDebrisLease<Candidate,SealArenaRevealMesh.Fragment>(local,queue,n);
        lease.advance(local,candidate->sourceClear(level,candidate.plate),
                candidate->plannedPiece(level,candidate.plate,center,candidate.material,candidate.seed));
        bursts.removeIf(b->local-b.received>SealArenaRevealMesh.MAX_BATCH_TICKS);
        if(bursts.size()>=MAX_BATCHES)bursts.removeFirst();
        bursts.add(new Burst(f.tick(),key,local,source,center,representatives.stream().map(SealArenaRevealRenderer::anchor).toList(),lease));
    }

    private static boolean sourceClear(ClientLevel level,Plate plate){
        var half=plate.half.scale(.85);
        return empty(level,new AABB(plate.center.subtract(half),plate.center.add(half)));
    }

    private static SealArenaRevealMesh.Fragment plannedPiece(ClientLevel level,Plate plate,
                                                               Vec3 center,int material,long seed){
        Vec3 from=plate.center;
        Vec3 desired=SealArenaRevealMesh.destination(from,center,seed);
        // Prefer the normal outward throw. A narrow stair, deck or surviving
        // wall can allow a shorter trajectory; unknown chunks never admit it.
        for(double reach:new double[]{1,.6,.25}){
            Vec3 target=from.lerp(desired,reach);
            Vec3 floor=surface(level,target,Math.min(level.getMaxY()-.1,from.y+.05),
                    Math.max(level.getMinY()+.05,Math.max(center.y-3,from.y-28)));
            double below=Math.max(level.getMinY()+.10,Math.max(center.y-2,from.y-19));
            Vec3 rest=new Vec3(target.x,Math.min(from.y,floor==null?below:floor.y),target.z);
            if(floor!=null){
                var probe=SealArenaRevealMesh.fragment(from,center,rest,plate.half,material,seed,true);
                rest=rest.add(0,SealArenaRevealMesh.restClearance(probe),0);
                if(rest.y>from.y)continue;
            }
            var piece=SealArenaRevealMesh.fragment(from,center,rest,plate.half,material,seed,floor!=null);
            if(SealArenaRevealMesh.clearFlight(piece,box->empty(level,box)))return piece;
        }
        // Never paint a slab flying out of solid terrain or an unloaded room.
        // The known anchor still receives its collapse cue.
        return null;
    }

    private static boolean empty(ClientLevel level,AABB box){
        if(box.minY<level.getMinY()||box.maxY>=level.getMaxY())return false;
        int y=(int)Math.floor(box.minY);
        for(int sx=(int)Math.floor(box.minX)>>4;sx<=(int)Math.floor(box.maxX)>>4;sx++){
            for(int sz=(int)Math.floor(box.minZ)>>4;sz<=(int)Math.floor(box.maxZ)>>4;sz++){
                if(!level.hasChunkAt(new BlockPos(sx<<4,y,sz<<4)))return false;
            }
        }
        return !level.getBlockCollisions(null,box).iterator().hasNext();
    }

    static Plate plate(SealSceneFractureFrame.Anchor a,List<SealSceneFractureFrame.Anchor> cells,
                       Set<SealSceneFractureFrame.Anchor> used){
        used.add(a);
        for(int[] step:new int[][]{{0,-1,0},{0,1,0},{1,0,0},{-1,0,0},{0,0,1},{0,0,-1}}){
            var b=adjacent(a,cells,used,step,1);
            if(b==null)continue;
            used.add(b);
            // Join only contiguous, individually confirmed equal material cells.
            // Never stretch the masonry across an untouched cell or empty space.
            var c=step[1]==0?null:adjacent(a,cells,used,step,2);
            if(c!=null){used.add(c);b=c;}
            Vec3 pa=anchor(a),pb=anchor(b),d=pb.subtract(pa);
            return new Plate(pa.lerp(pb,.5),new Vec3((1+Math.abs(d.x))*.5,
                    (1+Math.abs(d.y))*.5,(1+Math.abs(d.z))*.5));
        }
        return new Plate(anchor(a),new Vec3(.5,.5,.5));
    }
    private static SealSceneFractureFrame.Anchor adjacent(SealSceneFractureFrame.Anchor a,List<SealSceneFractureFrame.Anchor> cells,
                                                          Set<SealSceneFractureFrame.Anchor> used,int[] type,int n){
        for(var b:cells)if(b.x()==a.x()+type[0]*n&&b.y()==a.y()+type[1]*n&&b.z()==a.z()+type[2]*n
                &&a.material()==b.material()&&!used.contains(b))return b;
        return null;
    }
    static List<SealSceneFractureFrame.Anchor> representatives(List<SealSceneFractureFrame.Anchor> cells,Vec3 center){
        var group=new SealSceneFractureFrame.Anchor[16];
        for(var c:cells){
            double theta=Math.atan2(c.z()+.5-center.z,c.x()+.5-center.x);
            int sector=Math.floorMod((int)Math.round(theta*8/Math.PI),16);
            if(group[sector]==null||c.y()>group[sector].y())group[sector]=c;
        }
        var sectors=new ArrayList<Integer>(MAX_PLATES);
        // Farthest-sector sampling: honour real anchors and place a silhouette
        // around the full ring, rather than starving the back half of the ruin.
        while(sectors.size()<MAX_PLATES){
            int best=-1, spread=-1;
            for(int i=0;i<group.length;i++){
                if(group[i]==null||sectors.contains(i))continue;
                int gap=group.length;
                for(int chosen:sectors){
                    int diff=Math.abs(chosen-i);
                    gap=Math.min(gap,Math.min(diff,group.length-diff));
                }
                if(gap>spread||(gap==spread&&group[i].y()>group[best].y())){
                    spread=gap;
                    best=i;
                }
            }
            if(best<0)break;
            sectors.add(best);
        }
        sectors.sort(Integer::compare);
        var result=new ArrayList<SealSceneFractureFrame.Anchor>(sectors.size());
        for(int sector:sectors)result.add(group[sector]);
        return List.copyOf(result);
    }
    private static Vec3 anchor(SealSceneFractureFrame.Anchor a){return new Vec3(a.x()+.5,a.y()+.5,a.z()+.5);}
    private static long seed(long seed,SealSceneFractureFrame.Anchor a){
        return seed^((long)a.x()*0x9E3779B9L)^((long)a.y()*0xBF58476D1CE4E5B9L)^((long)a.z()*0x94D049BBL);
    }
    private static Vec3 ruinFloor(ClientLevel level,Decor plan,SealSceneFractureFrame.Anchor support,Vec3 p,int i){
        var block=BlockPos.containing(p);
        if(!level.hasChunkAt(block))return null;
        long local=level.getGameTime(), checked=plan.checked[i];
        if(checked==Long.MIN_VALUE||local<checked||local-checked>=12){
            plan.checked[i]=local;
            plan.floors[i]=surface(level,p,support.y()+1.30,support.y()-.35);
        }
        return plan.floors[i];
    }
    private static Vec3 surface(ClientLevel level,Vec3 base,double startY,double endY){
        if(startY<=endY)return null;
        var hit=clipIfReady(level,new Vec3(base.x,startY,base.z),new Vec3(base.x,endY,base.z));
        return hit!=null&&hit.getType()==HitResult.Type.BLOCK&&hit.getDirection()==Direction.UP?hit.getLocation():null;
    }
    private static net.minecraft.world.phys.BlockHitResult clipIfReady(ClientLevel level,Vec3 from,Vec3 to){
        if(!level.hasChunkAt(BlockPos.containing(from))||!level.hasChunkAt(BlockPos.containing(to)))return null;
        return level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
    }
    private static void draw(PoseStack.Pose matrix,VertexConsumer out,List<Face> faces,boolean emissive){
        for(var f:faces){
            var n=f.b.subtract(f.a).cross(f.c.subtract(f.a)).normalize();
            if(n.lengthSqr()<1e-8)continue;
            int tint=f.color;
            if(!emissive){
                double k=.72+.21*Math.abs(n.y)+.07*Math.abs(n.x);
                tint=(tint&0xff000000)|((int)((tint>>>16&255)*k)<<16)|((int)((tint>>>8&255)*k)<<8)|(int)((tint&255)*k);
            }
            float x=(f.mat%4)*32,y=(f.mat/4)*32;
            float u=(x+1.5f)/128,v=(y+1.5f)/64,u1=(x+30.5f)/128,v1=(y+30.5f)/64;
            vertex(matrix,out,f.a,n,u,v,tint);vertex(matrix,out,f.b,n,u1,v,tint);
            vertex(matrix,out,f.c,n,u1,v1,tint);vertex(matrix,out,f.d,n,u,v1,tint);
        }
    }
    private static void vertex(PoseStack.Pose m,VertexConsumer out,Vec3 p,Vec3 n,float u,float v,int tint){
        out.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor(tint).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
                .setNormal(m,(float)n.x,(float)n.y,(float)n.z);
    }
}
