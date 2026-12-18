package me.copimine.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeArrowVisual;
import me.copimine.fabric.SiegeBallistics;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import java.util.Optional;
import net.minecraft.world.phys.Vec3;

public final class SiegeMunitionMeshTest {
    private static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    private static void near(double a,double b,String why){check(Math.abs(a-b)<1e-8,why+": "+a+" != "+b);}
    private record Edge(int low,int high){}
    private static void closed(SiegeMunitionMesh.Part part){
        var use=new HashMap<Edge,Integer>();
        var direction=new HashMap<Edge,Integer>();
        var vertices=new HashSet<Integer>();
        double volume6=0;
        for(var f:part.faces()){
            var ids=new int[]{f.a(),f.b(),f.c(),f.d()};
            check(IntStream.of(ids).distinct().count()==4,"strict quad");
            var p=part.vertices();
            var a=p.get(ids[0]);var b=p.get(ids[1]);var c=p.get(ids[2]);var d=p.get(ids[3]);
            check(b.subtract(a).cross(c.subtract(a)).lengthSqr()>1e-11 &&
                    c.subtract(a).cross(d.subtract(a)).lengthSqr()>1e-11,"non-degenerate faces");
            volume6+=a.dot(b.cross(c))+a.dot(c.cross(d));
            for(int j=0;j<4;j++){
                int x=ids[j],y=ids[(j+1)%4];
                vertices.add(x);
                var edge=new Edge(Math.min(x,y),Math.max(x,y));
                use.merge(edge,1,Integer::sum);
                direction.merge(edge,x<y?1:-1,Integer::sum);
            }
        }
        check(use.values().stream().allMatch(n->n==2),"two faces per edge");
        check(direction.values().stream().allMatch(n->n==0),"consistent winding");
        check(vertices.size()-use.size()+part.faces().size()==2,"closed genus zero");
        check(volume6>0,"positive outward volume");
    }
    private static final class Capture implements SiegeMunitionMesh.Sink {
        final List<SiegeMunitionMesh.Vertex> vs=new ArrayList<>();
        int count;
        public void face(SiegeMunitionMesh.Vertex a,SiegeMunitionMesh.Vertex b,SiegeMunitionMesh.Vertex c,
                         SiegeMunitionMesh.Vertex d,Vec3 normal){
            count++;
            near(normal.lengthSqr(),1,"unit world normal");
            for(var p:List.of(a,b,c,d)){
                check(SiegeMunitionMesh.finite(p.pos()),"finite world vertex");
                check(p.u()>0&&p.u()<1&&p.v()>0&&p.v()<1,"UV inset inside atlas");
                vs.add(p);
            }
            int u=(int)(a.u()*4),v=(int)(a.v()*4);
            check(List.of(b,c,d).stream().allMatch(p->(int)(p.u()*4)==u&&(int)(p.v()*4)==v),"each quad samples one texture tile only");
            check(a.u()!=b.u()&&a.v()!=c.v(),"non-degenerate UV quad");
        }
        int tiles(){return (int)vs.stream().map(p->(int)(p.u()*4)+4*(int)(p.v()*4)).distinct().count();}
    }
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap(); // registry-only; no Minecraft client, server thread or level
        for(String bridge:List.of("me.copimine.client.input.SiegeArrowGroundAccess",
                "me.copimine.client.SiegeMunitionRenderer$ArrowFrameAccess")){
            var access=Class.forName(bridge,false,SiegeMunitionMeshTest.class.getClassLoader());
            check(access.isInterface()&&java.lang.reflect.Modifier.isPublic(access.getModifiers()),
                    "Minecraft render bytecode must be able to access "+bridge+" from a different package");
        }
        check(SiegeArrowVisual.shot(1,0)==SiegeArrowVisual.GUARD,"defender path");
        check(SiegeArrowVisual.shot(3,0)==SiegeArrowVisual.TRIPLE&&SiegeArrowVisual.shot(3,1)==SiegeArrowVisual.BOLT
                &&SiegeArrowVisual.shot(3,2)==SiegeArrowVisual.TRIPLE,"existing symmetric triple with a denser center shape");
        for(int i=0;i<5;i++)check(SiegeArrowVisual.shot(5,i)==SiegeArrowVisual.FAN,"existing fan volley");
        check(SiegeArrowVisual.shot(3,3)==null&&SiegeArrowVisual.shot(2,0)==null,"never assign an unrecognised volley");
        check(SiegeArrowVisual.decode(null)==null && SiegeArrowVisual.decode(Component.literal("copimine.internal.siege_arrow.bolt"))==null
                && SiegeArrowVisual.decode(Component.translatable("copimine.internal.siege_arrow.bolt"))==null,
                "ordinary arrows, arbitrary names and unverified translations stay vanilla");
        check(!SiegeMunitionRenderer.supportedOwner(true,false,false),"known player/non-W6 owner can never be skinned");
        check(SiegeMunitionRenderer.supportedOwner(false,false,false)&&SiegeMunitionRenderer.supportedOwner(true,true,false)
                &&SiegeMunitionRenderer.supportedOwner(true,false,true),"W6 marker survives tracking order and actual guard/Spire owners");
        for(var arrow:SiegeArrowVisual.values()){
            check(SiegeArrowVisual.decode(arrow.marker())==arrow,"vanilla synched component identifies "+arrow);
            check(arrow.marker().getString().isEmpty(),"reserved marker has a blank display fallback");
            var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
            try {
                var codec=ComponentSerialization.TRUSTED_OPTIONAL_STREAM_CODEC; // exactly the vanilla OPTIONAL_COMPONENT codec
                codec.encode(buffer,Optional.of(arrow.marker()));
                check(SiegeArrowVisual.decode(codec.decode(buffer).orElseThrow())==arrow,
                        "actual vanilla OPTIONAL_COMPONENT metadata round trip");
            }finally{buffer.release();}
            SiegeMunitionMesh.body(arrow).forEach(SiegeMunitionMeshTest::closed);
            var heading=new Vec3(.64,.49,-1.7);
            var frame=SiegeMunitionMesh.arrowBasis(heading,new Vec3(.31,.24,-.83),90,0,false);
            near(frame.forward().dot(heading.normalize()),1,"tracks actual oblique projectile velocity");
            var body=new Capture();
            SiegeMunitionMesh.emitArrow(arrow,frame,2.1,false,false,body);
            check(body.count>45 && body.tiles()>=4,"native textured shaft, head, bands and thick wooden/feathered vanes");
            var wake=new Capture();
            SiegeMunitionMesh.emitArrow(arrow,frame,2.1,false,true,wake);
            check(wake.count>12 && wake.vs.stream().mapToInt(x->x.argb()>>>24).min().orElse(-1)==0,"wake ends at zero opacity");
            check(wake.vs.stream().allMatch(x->x.pos().dot(frame.forward())<-.39),"wake cannot lead the shot");
            var grounded=new Capture();
            SiegeMunitionMesh.emitArrow(arrow,frame,2.1,true,true,grounded);
            check(grounded.count==0,"no wake once vanilla in-ground is synchronized");
        }
        var arrowCounts=new HashSet<Integer>();
        for(var arrow:SiegeArrowVisual.values()){
            int count=SiegeMunitionMesh.body(arrow).stream().mapToInt(part->part.vertices().size()).sum();
            arrowCounts.add(count);
        }
        check(arrowCounts.size()>=3,"volley appearances are not just exchanged textures");
        var from=new Vec3(-33,100,51);
        var target=new Vec3(-28,88,49);
        for(boolean cannon:new boolean[]{false,true}){
            var path=new SiegeBallistics(from,target,cannon);
            check(path.duration()==(cannon?32:48),"server-tracked clock untouched");
            SiegeMunitionMesh.body(cannon).forEach(SiegeMunitionMeshTest::closed);
            var anchor=SiegeMunitionMesh.pose(path,0);
            for(double age=0;age<=path.duration();age+=.25){
                var p=SiegeMunitionMesh.pose(path,age);
                check(p.center().equals(path.at(age)),"exact authoritative pose including impact endpoint");
                var velocity=target.subtract(from).add(0,(cannon?12:32)*(1-2*age/path.duration()),0).normalize();
                near(velocity.dot(p.basis().forward()),1,"derivative is actual physical X/Y/Z");
                near(p.basis().right().dot(anchor.basis().right()),1,"no pole roll between rising and falling sections");
            }
            var body=new Capture();var wake=new Capture();
            SiegeMunitionMesh.emit(path,path.duration()*.7,2,false,body);
            SiegeMunitionMesh.emit(path,path.duration()*.7,2,true,wake);
            check(body.count>40&&body.tiles()>=4,"material-specific siege model");
            check(wake.count==34&&wake.vs.stream().mapToInt(x->x.argb()>>>24).min().orElse(-1)==0,"curved finite closed wake and zero-opacity end");
            var expired=new Capture();
            SiegeMunitionMesh.emit(path,path.duration()+.1,2,false,expired);
            SiegeMunitionMesh.emit(path,-.01,2,true,expired);
            check(expired.count==0,"no pre-launch or post-terminal render");
            var fx=new Protocol.Fx(Protocol.Fx.BATTERY,from.x,from.y,from.z,target.x,target.y,target.z,0,
                    path.duration(),(cannon?"cannon":"stone")+":37:2");
            check(SiegeMunitionRenderer.battery(fx,Vec3.ZERO).equals(path),"keyed native battery consumes exactly same flight");
            var terminal=new Protocol.Fx(Protocol.Fx.BATTERY,from.x,from.y,from.z,target.x,target.y,target.z,0,0,"impact:37:2");
            check(SiegeMunitionRenderer.battery(terminal,Vec3.ZERO)==null,"terminal packet never manufactures a projectile");
            check(SiegeFxIds.terminal(fx,terminal),"terminal removes exact shot ID");
        }
        Path a=Path.of("resourcepacks/src/assets/copimine/textures/effect/siege_munitions.png");
        if(!Files.isRegularFile(a))a=Path.of("../..").resolve(a);
        var atlas=ImageIO.read(a.toFile());
        check(atlas.getWidth()==128&&atlas.getHeight()==128,"custom packed 16-tile UV source");
        check((atlas.getRGB(16,16)>>>24)==255&&(atlas.getRGB(0,127)>>>24)<255,"solid textures and separate translucent wakes");
        System.out.println("SiegeMunitionMeshTest PASS: W6-only 1/3/5 variants, six textured closed hulls, true 32/48 tick motion, bounded curved wakes and terminal shot keys.");
    }
}
