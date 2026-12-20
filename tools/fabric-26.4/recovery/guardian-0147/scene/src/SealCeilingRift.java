package me.copimine.client;

import me.copimine.fabric.SealSceneTimeline;
import me.copimine.fabric.event.SealCollapseSchedule;
import net.minecraft.world.phys.Vec3;

/** A narrow, ceiling-bound tear. Mesh and light only; anchors and time still come from the scene. */
public final class SealCeilingRift {
    private SealCeilingRift(){}
    private static double smooth(double t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
    private static double grain(long seed,int i){
        long h=SealSceneTimeline.seed(seed,1300L+i);return (h>>>11)*0x1.0p-53;
    }
    private static double length(double radius,double open){return Math.min(radius*.87,Math.clamp(radius*.64,8.5,22.0))*(.63+.37*open);}
    private static double taper(double t){return Math.pow(Math.max(.02,1-t*t),.77);}
    private static double warp(long seed,double t){return (.153*Math.sin(t*7.9+grain(seed,11)*6.28)+.112*Math.sin(t*14.1+.4))*taper(t);}
    private static double relief(long seed,double t){
        return (.115*Math.sin(t*6.4+grain(seed,26)*3.1)+.055*Math.sin(t*15.3+1.6))*taper(t);
    }
    private static double halfWidth(long seed,double t,double open){
        return (.063+.566*open)*taper(t)*(.94+.05*Math.sin(t*17+grain(seed,15)*5.1));
    }
    private static double lipWidth(long seed,double t,int side,double open){
        return (.042+.145*open)*taper(t)*(.73+.24*Math.sin(t*23+side*2.08+grain(seed,18)*6.2));
    }
    private static double coldImpulse(double age,double section,boolean held){
        if(held||age<58||age>95)return 0;
        double head=(age-58)/32.0;
        return (1-smooth(Math.abs(head-Math.abs(section))/.16))*smooth((age-58)/5)*(1-smooth((age-89)/6));
    }
    /** A quiet response on the roof only; no speculative debris or world edits. */
    private static double peelBeat(double age,double section,boolean held){
        if(held||age<112||age>216)return 0;
        int last=(int)Math.floor(age+2),first=(int)Math.ceil(age-12);
        double strength=0;
        for(int tick=first;tick<=last;tick++){
            // Read the same deterministic age table as the real journal pacing, not a duplicate beat list.
            if(SealCollapseSchedule.targetRibs(tick)==SealCollapseSchedule.targetRibs(tick-1))continue;
            double elapsed=age-tick;
            double envelope=smooth((elapsed+2)/2)*(1-smooth((elapsed-1.6)/10.4));
            double tip=.18+.69*smooth((elapsed+1)/11);
            double response=.42+.58*(1-smooth(Math.abs(tip-Math.abs(section))/.30));
            strength=Math.max(strength,envelope*response);
        }
        return strength;
    }
    private record Frame(Vec3 center,Vec3 longAxis,Vec3 cross){
        Vec3 at(double x,double side,double height){return center.add(longAxis.scale(x)).add(cross.scale(side)).add(0,height,0);}
    }
    private static Frame basis(Vec3 anchor,long seed){
        double yaw=SealSceneMesh.apertureAngle(seed);
        var u=new Vec3(Math.cos(yaw),0,Math.sin(yaw));return new Frame(anchor,u,new Vec3(-u.z,0,u.x));
    }
    private record Span(Vec3 mid,Vec3[] inner,Vec3[] bevel,Vec3[] shoulder,Vec3[] glint,Vec3[] lightInset,Vec3[] laminate,Vec3[] coreInside,Vec3[] coreOutside){}
    private static Span section(Frame f,long seed,double t,double halfLength,double open) {
        double cross=warp(seed,t)*(.34+.66*open),width=halfWidth(seed,t,open),x=t*halfLength;
        double slope=.069*Math.sin(t*17.0+grain(seed,25)*6.2)*open;
        double relief=relief(seed,t)*(.58+.42*open);
        Vec3[] in=new Vec3[2],edge=new Vec3[2],stone=new Vec3[2],shine=new Vec3[2],slim=new Vec3[2],laminate=new Vec3[2],coreIn=new Vec3[2],coreOut=new Vec3[2];
        for(int i=0;i<2;i++){
            int side=i==0?-1:1;
            double lip=lipWidth(seed,t,side,open), crack=width*(.72- .09*side*Math.sin(t*19));
            double y=-.222-.083*open+slope*side+relief;
            in[i]=f.at(x,cross+side*crack,-.104+slope*.20+relief*.37);
            edge[i]=f.at(x,cross+side*width,y);
            stone[i]=f.at(x,cross+side*(width+lip),-.150+slope*.55*side+relief*.57);
            // The real roof is forty blocks above the floor on the main arena.
            // Keep a narrow, raster-stable filigree there without widening the dark tear.
            double margin=(.028+.036*open)*taper(t);
            shine[i]=f.at(x,cross+side*(width-margin-lip*.085),y-.023);
            slim[i]=f.at(x,cross+side*(width+Math.min(.139*taper(t),lip*.94)),y-.022);
            laminate[i]=f.at(x,cross+side*(width-Math.max(.008,lip*.47)),y-.016);
            // Short opaque flecks survive subpixel transparency and use the same world-depth buffer.
            double core=.030+(.035+.036*Math.pow(Math.sin(t*14.9+i),2))*open*taper(t);
            coreIn[i]=f.at(x,cross+side*(width-core*.39),y-.053);
            coreOut[i]=f.at(x,cross+side*(width+core),y-.056-.021*i*open);
        }
        return new Span(f.at(x,cross,-.060+relief*.26),in,edge,stone,shine,slim,laminate,coreIn,coreOut);
    }
    static Vec3 closingGlint(Vec3 roof,long seed,double radius,double distance,int side,double along,double across,double depth){
        // Independent renderer, same coordinate frame as the roof. Mirrors the existing envelope's fold.
        var f=basis(roof,seed);
        double cross=warp(seed,distance)+side*(halfWidth(seed,distance,1)+.022);
        return f.at(distance*length(radius,1)*along,cross*across,(-.331+relief(seed,distance)) * depth);
    }
    private static int rgba(int rgb,double alpha){return Math.clamp((int)Math.round(alpha),0,255)<<24|rgb;}
    private static void under(SealSceneMesh.Sink sink,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color,boolean lit){
        var normal=b.subtract(a).cross(c.subtract(a));
        if(normal.lengthSqr()<1e-12)return;
        if(normal.y>0){
            // Triangular facets use a repeated fourth vertex; preserve a non-degenerate first triangle when flipping it.
            if(c.equals(d))sink.face(a,c,b,b,mat,color,lit);
            else sink.face(a,d,c,b,mat,color,lit);
        }else sink.face(a,b,c,d,mat,color,lit);
    }
    public static void redirect(Object sink,long seed,double x,double z,double roof,double radius,double height,
                                double age,boolean held,int integrity,double reactionAge,int detail){
        rupture((SealSceneMesh.Sink)sink,seed,x,z,roof,radius,height,age,held,integrity,reactionAge,detail);
    }
    static void rupture(SealSceneMesh.Sink sink,long seed,double x,double z,double roof,double radius,double height,
                        double age,boolean held,int integrity,double reactionAge,int detail){
        if(!Double.isFinite(x+z+roof+radius+height+age)||height<3||radius<=0||age<0)return;
        double opening=SealSceneMesh.opening(age,held);
        double warning=held?0:smooth((age-7)/19);
        if(opening<.001&&warning<.001)return;
        var f=basis(new Vec3(x,roof,z),seed);
        double len=length(radius,opening), shine=(.38+.62*opening)*Math.max(warning,opening);
        // Presentation damage comes from the signed scene state, not a local clock or a guessed player action.
        double reaction=Double.isFinite(reactionAge)?Math.clamp(SealSceneMesh.reaction(integrity,reactionAge),0,1):0;
        int slices=detail<=0?12:detail==1?18:24;
        Span previous=section(f,seed,-1,len,opening);
        for(int i=1;i<=slices;i++){
            double t=-1+2.0*i/slices;
            var next=section(f,seed,t,len,opening);
            double segment=t-1.0/slices;
            double front=coldImpulse(age,segment,held);
            double load=peelBeat(age,segment,held);
            for(int j=0;j<2;j++){
                under(sink,previous.mid,next.mid,next.inner[j],previous.inner[j],SealSceneMesh.ABYSS,
                        (i+j)%3==0?0xff362c43:0xff211c2c,false);
                // Interrupted second edge, darker than the lip: a recessed strata
                // glint rather than an expanding, bright portal plane.
                if(opening>.30 && (i%6==j+1 || i%6==j+2)){
                    Vec3 a=previous.mid.lerp(previous.inner[j],.61).add(0,-.013,0);
                    Vec3 b=next.mid.lerp(next.inner[j],.61).add(0,-.013,0);
                    Vec3 c=next.mid.lerp(next.inner[j],.76).add(0,-.013,0);
                    Vec3 d=previous.mid.lerp(previous.inner[j],.76).add(0,-.013,0);
                    under(sink,a,b,c,d,SealSceneMesh.EDGE,rgba(0x9a80b8,(48+33*front)*shine),true);
                }
                under(sink,previous.inner[j],next.inner[j],next.bevel[j],previous.bevel[j],SealSceneMesh.CUT,
                        i%5==j?0xff847a87:0xff6a606f,false);
                under(sink,previous.bevel[j],next.bevel[j],next.shoulder[j],previous.shoulder[j],SealSceneMesh.STONE,
                        i%4==j?0xff847d84:0xff777079,false);
                // Leave small dark gaps. A foreground opaque world surface still wins the render depth test.
                if(i%5!=j+1 || front>.18 || load>.36){
                    boolean warmKnot=i%7==j;
                    under(sink,previous.glint[j],next.glint[j],next.lightInset[j],previous.lightInset[j],SealSceneMesh.EDGE,
                        rgba(warmKnot?0xe3c7a6:0xdbcaec,
                            Math.min(230,(143+24*(warmKnot?1:0)+51*front+(i%3)*6+22*reaction+42*load)*shine)),true);
                }
                // Exposed strata glint intermittently; no broad additive layer over the aperture or terrain.
                if(opening>.25 && (i%4==j+1 || i%6==2))
                    under(sink,previous.laminate[j],next.laminate[j],next.glint[j],previous.glint[j],SealSceneMesh.CUT,
                        rgba(i%3==j?0xd0bfa5:0xc2b3d2,Math.min(158,(87+42*front+26*reaction)*shine)),true);
                if((opening>.17 || warning>.37) && i%5!=(j+1)*2 && i%9!=j+3 && Math.abs(t-1.0/slices)<.97)
                    under(sink,previous.coreInside[j],next.coreInside[j],next.coreOutside[j],previous.coreOutside[j],
                        SealSceneMesh.EDGE,j==0?0xffdfc4ae:0xffcbb9e1,false);
            }
            previous=next;
        }
        if(opening>.35 && detail>0)vault(sink,f,seed,len,opening,age,held,reaction,detail);
        if(opening>.35)roofFaults(sink,f,seed,len,opening,age,held,detail);
        if(opening<.27)return;
        // A handful of sources are dimensional facets, not a row of glowing beads.
        int stars=detail<=0?3:detail==1?5:7;
        for(int i=0;i<stars;i++){
            double t=(grain(seed,40+i)*2-1)*.84, w=halfWidth(seed,t,opening);
            double side=warp(seed,t)*(.34+.66*opening)+(grain(seed,92+i)*2-1)*w*.36;
            double size=(.038+.045*grain(seed,135+i))*opening;
            double depth=-.191-.090*grain(seed,166+i)+relief(seed,t)*.35;
            var p=f.at(t*len,side,depth);
            jewel(sink,p,f.longAxis,f.cross,size*1.25,size*.73,.07+.08*grain(seed,177+i),SealSceneMesh.STAR,
                    i%4==0?0xffffebce:0xffece6ff);
        }
        // Three short knots are welded to alternating lips. Hold the geometry fixed when gameplay integrity changes.
        if(opening>.51){
            double[] sites=detail<=0?new double[]{-.53,.58}:new double[]{-.53,.07,.58};
            for(int i=0;i<sites.length;i++){
                double t=sites[i]+(grain(seed,200+i)-.50)*.069;
                int side=i==1?1:-1;
                double w=(.136+.071*grain(seed,207+i))*opening;
                var p=f.at(t*len,warp(seed,t)*(.34+.66*opening)+side*(halfWidth(seed,t,opening)+.025),
                        -.325+relief(seed,t));
                jewel(sink,p,f.longAxis,f.cross,w,.052+.062*opening,.122,SealSceneMesh.EDGE,
                        i==0?0xffd0ac94:0xffc2b5d7);
            }
        }
    }
    // Two articulated ribs unzip along the physical ceiling seam. The lowest LOD keeps only the aperture.
    private static void vault(SealSceneMesh.Sink sink,Frame f,long seed,double length,double open,
                              double age,boolean held,double reaction,int detail){
        int pairs=detail==1?6:10;
        double reach=held?1:smooth((age-64)/94);
        double slope=held?0:smooth((age-154)/35);
        for(int i=0;i<pairs;i++){
            double t=2.0*(i+.5)/pairs-1;
            double lift=smooth((reach-.71*Math.abs(t))/.29)*smooth((open-.35)/.48);
            if(lift<.01)continue;
            double phase=lift*(1-.28*slope);
            double hinge=warp(seed,t)*(.34+.66*open);
            double run=.71*length/pairs;
            // Each pair responds to the actual damage beat. No anticipatory floor or hit markers.
            double width=halfWidth(seed,t,open);
            for(int sign:new int[]{-1,1}){
                double root=hinge+sign*(width+.08);
                double outer=root+sign*(.09+.47*phase);
                double x=t*length;
                double z=-.43-.17*phase;
                double fall=.14*lift*(1-t*t);
                Vec3 a=f.at(x-run,root,-.385), b=f.at(x+run,root,-.385);
                Vec3 c=f.at(x+run*.48,outer,z), d=f.at(x-run*.48,outer,z);
                Vec3 tip=f.at(x,hinge+sign*(width+.09+.18*phase),z-fall);
                under(sink,a,b,tip,tip,SealSceneMesh.ABYSS,0xff463950,false);
                under(sink,b,c,tip,tip,SealSceneMesh.EDGE,0xff9a849c,false);
                under(sink,d,a,tip,tip,SealSceneMesh.EDGE,0xff665675,false);
                double spark=Math.max(reaction,1-smooth(Math.abs(reach-.71*Math.abs(t)-.22)/.17));
                under(sink,c,d,tip,tip,SealSceneMesh.EDGE,spark>.48?0xffffe8bb:0xffb49ac7,spark>.48);
            }
        }
    }

    /** Broken mortar branches, entirely beneath the signed roof and narrower than two blocks. */
    private static void roofFaults(SealSceneMesh.Sink sink,Frame f,long seed,double length,double open,
                                   double age,boolean held,int detail){
        int count=detail<=0?2:detail==1?4:6;
        for(int i=0;i<count;i++){
            double t=-.71+1.39*(i+.22+.49*grain(seed,350+i))/count;
            double sign=i%2==0?1:-1;
            double shift=(t>.08?1:-1)*(.025+.039*grain(seed,381+i));
            double bow=warp(seed,t)*(.34+.66*open);
            double lip=halfWidth(seed,t,open);
            double reach=(.41+.36*grain(seed,410+i))*open*taper(t);
            double height=-.216-.055*open+relief(seed,t)*.68;
            Vec3 a=f.at(t*length,bow+sign*(lip-.045),height-.038);
            Vec3 b=f.at((t+shift*.44)*length,bow+sign*(lip+reach*.49),height);
            Vec3 c=f.at((t+shift)*length,bow+sign*(lip+reach),height+.046);
            Vec3 offset=f.longAxis.scale(.030+open*.039);
            under(sink,a.subtract(offset),b.subtract(offset.scale(.7)),b.add(offset),a.add(offset),
                    SealSceneMesh.CUT,0xff524b54,false);
            under(sink,b.subtract(offset.scale(.7)),c,b.add(offset.scale(.65)),b.add(offset.scale(.65)),SealSceneMesh.CUT,0xff625a63,false);
            double energy=peelBeat(age,t,held);
            if(detail>0&&energy>.09){
                Vec3 lift=new Vec3(0,-.015,0);
                under(sink,a.add(lift),b.add(lift),b.add(lift).add(offset.scale(.54)),a.add(lift).add(offset.scale(.54)),
                        SealSceneMesh.EDGE,rgba(i%3==0?0xc6a482:0xa69ab9,165*energy),true);
            }
        }
    }
    private static void jewel(SealSceneMesh.Sink sink,Vec3 p,Vec3 along,Vec3 cross,double x,double z,double depth,
                              int mat,int color) {
        Vec3 a=p.subtract(along.scale(x)),b=p.add(cross.scale(z));
        Vec3 c=p.add(along.scale(x)),d=p.subtract(cross.scale(z));
        Vec3 tip=p.add(0,-depth,0);
        under(sink,a,b,tip,tip,mat,color,false);
        under(sink,b,c,tip,tip,mat,color,false);
        under(sink,c,d,tip,tip,mat,color,false);
        under(sink,d,a,tip,tip,mat,color,false);

    }
}
