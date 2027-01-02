package me.copimine.client.brew;
import java.util.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.brew.SimpleBrewFrame;
import me.copimine.fabric.brew.SimpleBrewShape;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import com.mojang.math.Axis;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class SimpleBrewClient implements ClientModInitializer {
    static final Identifier IRON=Identifier.fromNamespaceAndPath("copimine","textures/brew/boiler_iron.png");
    static final Identifier LIQUID=Identifier.fromNamespaceAndPath("copimine","textures/brew/brew_liquid.png");
    record View(SimpleBrewFrame frame,long last){}
    record Visible(ClientLevel level,Set<Long> cells,List<SimpleBrewFrame> frames){}
    private static volatile Visible visible=new Visible(null,Set.of(),List.of());
    private static final Map<UUID,View> views=new LinkedHashMap<>();
    private static long now;
    private static boolean pot(BlockState s){return s.is(Blocks.CAULDRON)||s.is(Blocks.WATER_CAULDRON);}
    public static boolean hide(ClientLevel w,BlockPos p,BlockState s){var v=visible;return v.level==w&&pot(s)&&v.cells.contains(p.asLong());}
    public void onInitializeClient(){
        ClientPlayNetworking.registerGlobalReceiver(SimpleBrewFrame.ID,(f,ctx)->ctx.client().execute(()->receive(ctx.client(),f)));
        ClientPlayConnectionEvents.JOIN.register((h,s,m)->clear(m));ClientPlayConnectionEvents.DISCONNECT.register((h,m)->clear(m));
        ClientTickEvents.END_CLIENT_TICK.register(m->{now++;if(m.level==null||visible.level!=m.level){clear(m);return;}views.entrySet().removeIf(x->now-x.getValue().last>75);publish(m);});
        LevelRenderEvents.COLLECT_SUBMITS.register(SimpleBrewClient::render);
    }
    static void receive(Minecraft m,SimpleBrewFrame f){
        if(m.level==null||!m.level.dimension().identifier().toString().equals(f.dimension()))return;
        if(f.remove())views.remove(f.id());
        else{
            Set<BlockPos> cells=new HashSet<>(f.cells());views.entrySet().removeIf(x->!x.getKey().equals(f.id())&&x.getValue().frame.cells().stream().anyMatch(cells::contains));
            if(views.size()<256||views.containsKey(f.id()))views.put(f.id(),new View(f,now));
        }publish(m);
    }
    static void clear(Minecraft m){views.clear();publish(m);}
    static void publish(Minecraft m){
        var level=m.level;var frames=new ArrayList<SimpleBrewFrame>();var cells=new HashSet<Long>();
        if(level!=null)for(var v:views.values()){
            var f=v.frame;if(!level.dimension().identifier().toString().equals(f.dimension())||f.cells().stream().anyMatch(p->!level.hasChunkAt(p)||!pot(level.getBlockState(p))))continue;
            frames.add(f);for(var p:f.cells())cells.add(p.asLong());
        }
        var previous=visible;var immutable=Set.copyOf(cells);
        if(previous.level==level&&previous.cells.equals(immutable)&&previous.frames.equals(frames))return;
        visible=new Visible(level,immutable,List.copyOf(frames));
        var dirty=new HashSet<Long>();for(var p:previous.cells)if(previous.level!=level||!cells.contains(p))dirty.add(SectionPos.asLong(BlockPos.of(p)));
        for(var p:cells)if(previous.level!=level||!previous.cells.contains(p))dirty.add(SectionPos.asLong(BlockPos.of(p)));
        if(level!=null)for(long k:dirty){var section=SectionPos.of(k);level.setSectionDirtyWithNeighbors(section.x(),section.y(),section.z());}
    }
    record Quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,boolean liquid){}
    static Vec3 v(double x,double y,double z){return new Vec3(x,y,z);}
    static void q(List<Quad> out,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,boolean liq){out.add(new Quad(a,b,c,d,color,liq));}
    static void horizontal(List<Quad> out,double x,double z,double X,double Z,double y,int color,boolean liq){q(out,v(x,y,z),v(x,y,Z),v(X,y,Z),v(X,y,z),color,liq);}
    static void box(List<Quad> out,double x,double y,double z,double X,double Y,double Z,int color){
        horizontal(out,x,z,X,Z,Y,color,false);q(out,v(x,y,z),v(X,y,z),v(X,Y,z),v(x,Y,z),color,false);
        q(out,v(X,y,Z),v(x,y,Z),v(x,Y,Z),v(X,Y,Z),color,false);
        q(out,v(x,y,Z),v(x,y,z),v(x,Y,z),v(x,Y,Z),color,false);q(out,v(X,y,z),v(X,y,Z),v(X,Y,Z),v(X,Y,z),color,false);
        q(out,v(x,y,Z),v(X,y,Z),v(X,y,z),v(x,y,z),color,false);
    }
    public static List<Quad> geometry(SimpleBrewFrame f,double time){
        var out=new ArrayList<Quad>();var occupied=new HashSet<>(f.cells());
        final double w=2/16.0,bottom=3/16.0,rim=15/16.0;
        for(var p:f.cells()){
            double x=p.getX(),y=p.getY(),z=p.getZ();boolean west=!occupied.contains(p.west()),east=!occupied.contains(p.east()),north=!occupied.contains(p.north()),south=!occupied.contains(p.south());
            // Each bottom ends at the cell boundary; no upright walls or rim across shared edges.
            horizontal(out,x,z,x+1,z+1,y+bottom,0xffaeb3b7,false);
            q(out,v(x,y+bottom-.04,z+1),v(x+1,y+bottom-.04,z+1),v(x+1,y+bottom-.04,z),v(x,y+bottom-.04,z),0xff80868c,false);
            if(west)box(out,x,y+bottom-.04,z,x+w,y+rim,z+1,0xffc7c9cd);
            if(east)box(out,x+1-w,y+bottom-.04,z,x+1,y+rim,z+1,0xffb5bbc2);
            if(north)box(out,x+(west?w:0),y+bottom-.04,z,x+1-(east?w:0),y+rim,z+w,0xffaab0b8);
            if(south)box(out,x+(west?w:0),y+bottom-.04,z+1-w,x+1-(east?w:0),y+rim,z+1,0xffc1c5cb);
            if(west&&north)box(out,x+.035,y,z+.035,x+.22,y+bottom,z+.22,0xff9299a0);
            if(west&&south)box(out,x+.035,y,z+.78,x+.22,y+bottom,z+.965,0xff9299a0);
            if(east&&north)box(out,x+.78,y,z+.035,x+.965,y+bottom,z+.22,0xff9299a0);
            if(east&&south)box(out,x+.78,y,z+.78,x+.965,y+bottom,z+.965,0xff9299a0);
            if(f.water()>0){
                double h=surface(f,p,time);
                horizontal(out,x+(west?w:0),z+(north?w:0),x+1-(east?w:0),z+1-(south?w:0),h,0xf9000000|f.color(),true);
            }
        }
        return out;
    }
    static double surface(SimpleBrewFrame f,BlockPos p,double time){
        return p.getY()+.27+.48*f.water()+((f.phase()==1&&f.warm())?.006*Math.sin(time*.095):0);
    }
    public record Ingredient(ItemStack stack,Vec3 center,double radius,double yaw,double tilt){}
    /** One bounded mini-model per actually contributed distinct stack; no world entity. */
    public static List<Ingredient> ingredientGeometry(SimpleBrewFrame f,double time){
        if(f.remove()||f.phase()==2||f.water()<=0||f.ingredients().isEmpty())return List.of();
        var cells=new ArrayList<>(f.cells());cells.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
        int n=f.ingredients().size(),size=cells.size();var out=new ArrayList<Ingredient>();
        // Spread across actual cells, no interpolation across exposed outer walls or concave corners.
        var groups=new TreeMap<Integer,List<Integer>>();
        for(int i=0;i<n;i++)groups.computeIfAbsent(Math.min(size-1,i*size/n),k->new ArrayList<>()).add(i);
        double seed=(f.id().getLeastSignificantBits()&1023)/1024.0*Math.PI*2;
        for(var group:groups.entrySet()){
            var cell=cells.get(group.getKey());var ids=group.getValue();int k=ids.size();
            double ring=k==1?0:k<=3?.205:.237;
            double radius=k==1?.120:k<=4?.105:k<=6?.091:.077;
            for(int j=0;j<k;j++){
                int i=ids.get(j);double angle=seed+2*Math.PI*j/k+time*.009;
                double drift=.008*Math.sin(time*.057+i*2.7),bob=.008*Math.sin(time*.084+i*1.7+seed);
                var center=v(cell.getX()+.5+Math.cos(angle)*(ring+drift),surface(f,cell,time)+radius*.38+.012+bob,cell.getZ()+.5+Math.sin(angle)*(ring+drift));
                out.add(new Ingredient(f.ingredients().get(i),center,radius,Math.sin(time*.025+i)*12,-51+Math.sin(time*.037+i)*6));
            }
        }
        return List.copyOf(out);
    }
    static void renderIngredient(Ingredient sample,ClientLevel world,Vec3 camera,SubmitNodeCollector collector,int seed){
        // Resolve vanilla/custom item model exactly as the regular native renderer, including data-component model, tint and glint.
        var state=new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForTopItem(state,sample.stack(),ItemDisplayContext.FIXED,world,null,seed);
        if(state.isEmpty())return;
        var bounds=state.getModelBoundingBox();double diagonal=bounds.getMinPosition().distanceTo(bounds.getMaxPosition());
        if(!Double.isFinite(diagonal)||diagonal<1e-6)return;
        float scale=(float)(2*sample.radius()/diagonal);if(!Float.isFinite(scale))return;
        var pose=new PoseStack();pose.translate(sample.center().subtract(camera));
        // Incline sprite toward a viewer, leaving the liquid visible. Actual model bounding sphere avoids any wall intersection.
        var toward=camera.subtract(sample.center());
        pose.rotateDegrees(Axis.YP,(float)(Math.toDegrees(Math.atan2(toward.x,toward.z))+sample.yaw()));
        pose.rotateDegrees(Axis.XP,(float)sample.tilt());pose.scale(scale,scale,scale);pose.translate(bounds.getCenter().scale(-1));
        state.submit(pose,collector,15728848,OverlayTexture.NO_OVERLAY,0);
    }
    static void render(LevelSubmitContext context){
        var visibleNow=visible;if(visibleNow.level==null||visibleNow.frames.isEmpty())return;
        var state=context.levelState();Vec3 camera=state.cameraRenderState.pos;double time=state.gameTime+state.worldPartialTicks;
        var walls=new ArrayList<Quad>();var liquid=new ArrayList<Quad>();var ingredients=new ArrayList<Ingredient>();
        for(var f:visibleNow.frames){if(f.cells().stream().noneMatch(p->Vec3.atCenterOf(p).distanceToSqr(camera)<64*64))continue;
            for(var a:geometry(f,time))if(a.liquid)liquid.add(a);else walls.add(a);
            // Ingredient mini-models are tiny, avoid costly submissions beyond a playable inspection distance.
            if(f.cells().stream().anyMatch(p->Vec3.atCenterOf(p).distanceToSqr(camera)<24*24))ingredients.addAll(ingredientGeometry(f,time));
        }
        var collector=context.submitNodeCollector();
        if(!walls.isEmpty())collector.submitCustomGeometry(new PoseStack(),RenderTypes.entityCutout(IRON),(pose,buffer)->emit(walls,camera,pose,buffer,15728848));
        if(!liquid.isEmpty())collector.submitCustomGeometry(new PoseStack(),RenderTypes.entityTranslucent(LIQUID),(pose,buffer)->emit(liquid,camera,pose,buffer,15728848));
        for(var ingredient:ingredients)if(ingredient.center().distanceToSqr(camera)<24*24)renderIngredient(ingredient,visibleNow.level,camera,collector,ItemStack.hashItemAndComponents(ingredient.stack()));
    }
    static void emit(List<Quad> faces,Vec3 camera,PoseStack.Pose pose,VertexConsumer buffer,int light){
        for(var a:faces){var n=a.b.subtract(a.a).cross(a.c.subtract(a.a)).normalize();vertex(a.a,camera,n,pose,buffer,a.color,0,0,light);vertex(a.b,camera,n,pose,buffer,a.color,0,1,light);vertex(a.c,camera,n,pose,buffer,a.color,1,1,light);vertex(a.d,camera,n,pose,buffer,a.color,1,0,light);}
    }
    static void vertex(Vec3 p,Vec3 c,Vec3 n,PoseStack.Pose pose,VertexConsumer b,int color,float u,float v,int light){
        var x=p.subtract(c);b.addVertex(pose,(float)x.x,(float)x.y,(float)x.z).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
    }
}
