package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.SiegeArrowVisual;
import me.copimine.fabric.SiegeBallistics;
import net.minecraft.world.phys.Vec3;

/** Textured closed components in local +Z, then transformed onto observed or authoritative flight. */
final class SiegeMunitionMesh {
    enum Tile {
        ASH_WOOD,BONE,RED_FLETCH,TEAL_FLETCH,
        IRON,BLACK_IRON,BRONZE,RIVETS,
        BASALT,CERAMIC,FUSE,COPPER,
        DUST,SMOKE,HEAT,FEATHER_TRACE;
        float u(int side){return ((ordinal()%4)*32+(side==0?.5f:31.5f))/128;}
        float v(int side){return ((ordinal()/4)*32+(side==0?.5f:31.5f))/128;}
    }
    record Vertex(Vec3 pos,float u,float v,int argb){}
    @FunctionalInterface interface Sink {
        void face(Vertex a,Vertex b,Vertex c,Vertex d,Vec3 normal);
    }
    record Basis(Vec3 right,Vec3 up,Vec3 forward){
        Vec3 at(Vec3 p){return right.scale(p.x).add(up.scale(p.y)).add(forward.scale(p.z));}
    }
    record FlightPose(Vec3 center,Basis basis){}
    record Face(int a,int b,int c,int d,Tile tile){}
    record Part(List<Vec3> vertices,List<Face> faces){
        Part{vertices=List.copyOf(vertices);faces=List.copyOf(faces);}
        Part offset(Vec3 p){return new Part(vertices.stream().map(p::add).toList(),faces);}
    }
    private record Ring(double z,double rx,double ry,Tile forward){}
    private record Wake(double ticks,double rear,double middle,double front,int alpha,Tile tile){}
    private static final Vec3 LIGHT=new Vec3(.48,.77,.42).normalize();
    private static final double STEP=.12;

    private static Ring r(double z,double rx,double ry,Tile material){return new Ring(z,rx,ry,material);}

    // Unfinished wood, iron arrowhead, stacked red wool tails and a thin ferrule.
    private static final List<Part> GUARD=arrow(
            loft(4,Math.PI/4,0,r(-.51,.040,.040,Tile.ASH_WOOD),r(.39,.040,.040,Tile.ASH_WOOD)),
            loft(4,Math.PI/4,0,r(.28,.11,.08,Tile.IRON),r(.48,.08,.048,Tile.IRON),r(.59,.012,.014,Tile.IRON)),
            loft(6,0,0,r(.24,.046,.046,Tile.BRONZE),r(.34,.046,.046,Tile.BRONZE)),Tile.RED_FLETCH,.13,.34);
    // Marked outer bolts of the committed 3-shot lane.
    private static final List<Part> TRIPLE=arrow(
            loft(6,0,0,r(-.55,.040,.040,Tile.BONE),r(.31,.040,.040,Tile.BONE)),
            loft(6,0,0,r(.24,.098,.061,Tile.BRONZE),r(.42,.091,.077,Tile.IRON),r(.64,.015,.013,Tile.IRON)),
            loft(6,0,0,r(-.15,.050,.050,Tile.BRONZE),r(-.01,.050,.050,Tile.BRONZE)),Tile.TEAL_FLETCH,.16,.34);
    // Centermost bolt only changes silhouette, never damage or penetration.
    private static final List<Part> BOLT=arrow(
            loft(6,0,0,r(-.62,.060,.060,Tile.BLACK_IRON),r(.24,.060,.060,Tile.IRON)),
            loft(8,Math.PI/8,0,r(.18,.086,.084,Tile.RIVETS),r(.28,.159,.119,Tile.BLACK_IRON),
                    r(.41,.148,.111,Tile.BRONZE),r(.55,.085,.077,Tile.IRON),r(.76,.017,.024,Tile.IRON)),
            loft(8,Math.PI/8,0,r(-.15,.076,.076,Tile.BRONZE),r(-.04,.077,.077,Tile.RIVETS)),Tile.RED_FLETCH,.18,.41);
    // Light fletched arrows for the wider 5-shot volley, not a reskinned bolt.
    private static final List<Part> FAN=arrow(
            loft(4,Math.PI/4,0,r(-.48,.027,.038,Tile.BONE),r(.28,.030,.037,Tile.ASH_WOOD)),
            loft(6,0,0,r(.22,.069,.056,Tile.COPPER),r(.35,.079,.053,Tile.COPPER),r(.49,.013,.012,Tile.BRONZE)),
            loft(4,Math.PI/4,0,r(-.09,.035,.045,Tile.BRONZE),r(-.02,.035,.045,Tile.BRONZE)),Tile.TEAL_FLETCH,.17,.28);

    // Asymmetrically chipped stone projectile, terracotta collar and woven fuse plug.
    private static final List<Part> MORTAR=List.of(
            loft(8,Math.PI/8,.145,r(-.53,.145,.165,Tile.BASALT),r(-.40,.330,.34,Tile.BASALT),
                    r(-.13,.478,.437,Tile.CERAMIC),r(.02,.497,.455,Tile.BASALT),
                    r(.27,.415,.389,Tile.BASALT),r(.49,.254,.243,Tile.BASALT),r(.59,.113,.108,Tile.CERAMIC)),
            loft(6,Math.PI/6,0,r(-.47,.10,.10,Tile.BRONZE),r(-.59,.094,.094,Tile.FUSE),r(-.67,.077,.077,Tile.FUSE))
                    .offset(new Vec3(.045,.08,0)),
            loft(4,Math.PI/4,0,r(.12,.078,.073,Tile.CERAMIC),r(.34,.081,.067,Tile.BASALT))
                    .offset(new Vec3(-.278,.206,0)));
    // Elongated iron and bronze siege projectile with aft casting bands, no shared stone core.
    private static final List<Part> CANNON=List.of(
            loft(10,Math.PI/10,0,r(-.62,.195,.195,Tile.RIVETS),r(-.51,.302,.302,Tile.BRONZE),
                    r(-.38,.321,.321,Tile.BLACK_IRON),r(.12,.319,.319,Tile.RIVETS),r(.25,.322,.322,Tile.BRONZE),
                    r(.37,.282,.282,Tile.COPPER),r(.56,.190,.190,Tile.COPPER),r(.74,.058,.058,Tile.IRON)),
            loft(8,Math.PI/8,0,r(-.665,.104,.104,Tile.HEAT),r(-.591,.129,.129,Tile.BRONZE)));

    private static List<Part> arrow(Part shaft,Part tip,Part collar,Tile feathers,double span,double length){
        var result=new ArrayList<Part>();
        result.add(shaft);result.add(tip);result.add(collar);
        for(int i=0;i<4;i++)result.add(vane(Math.PI*i/2,span,length,feathers));
        return List.copyOf(result);
    }
    private static Part vane(double angle,double span,double length,Tile tile){
        var points=new ArrayList<Vec3>();
        for(double thickness:new double[]{-.014,.014}){
            for(var p:List.of(new Vec3(.026,thickness,-.48),new Vec3(span,thickness,-.51),
                    new Vec3(span*.84,thickness,-.405),new Vec3(.027,thickness,-.51+length))){
                points.add(new Vec3(p.x*Math.cos(angle)-p.y*Math.sin(angle),p.x*Math.sin(angle)+p.y*Math.cos(angle),p.z));
            }
        }
        return new Part(points,List.of(new Face(0,1,2,3,tile),new Face(4,7,6,5,tile),
                new Face(0,4,5,1,tile),new Face(1,5,6,2,tile),new Face(2,6,7,3,tile),new Face(3,7,4,0,tile)));
    }

    private static Part loft(int n,double rotation,double chips,Ring... input){
        var rings=List.of(input).stream().sorted(java.util.Comparator.comparingDouble(Ring::z)).toList();
        var points=new ArrayList<Vec3>();
        var quads=new ArrayList<Face>();
        for(int i=0;i<rings.size();i++){
            var ring=rings.get(i);
            for(int j=0;j<n;j++){
                double a=rotation+2*Math.PI*j/n;
                double change=1+chips*Math.sin((j*2.39+i*.37));
                points.add(new Vec3(Math.cos(a)*ring.rx*change,Math.sin(a)*ring.ry*change,ring.z));
            }
        }
        for(int i=0;i<rings.size()-1;i++)for(int j=0;j<n;j++){
            int lower=i*n,upper=lower+n,k=(j+1)%n;
            quads.add(new Face(lower+j,lower+k,upper+k,upper+j,rings.get(i).forward));
        }
        cap(quads,0,n,rings.getFirst().forward,true);
        cap(quads,(rings.size()-1)*n,n,rings.getLast().forward,false);
        return new Part(points,quads);
    }
    private static void cap(List<Face> faces,int start,int sides,Tile tile,boolean reverse){
        for(int j=1;j<sides-2;j+=2){
            int a=start,b=start+j,c=start+j+1,d=start+j+2;
            faces.add(reverse?new Face(a,d,c,b,tile):new Face(a,b,c,d,tile));
        }
    }

    static List<Part> body(SiegeArrowVisual style){return switch(style){
        case GUARD->GUARD;case TRIPLE->TRIPLE;case BOLT->BOLT;case FAN->FAN;
    };}
    static List<Part> body(boolean cannon){return cannon?CANNON:MORTAR;}

    private static Wake arrowWake(SiegeArrowVisual style){return switch(style){
        case GUARD->new Wake(.67,.016,.024,.032,115,Tile.FEATHER_TRACE);
        case TRIPLE->new Wake(.84,.018,.032,.041,147,Tile.SMOKE);
        case BOLT->new Wake(1.11,.022,.043,.063,215,Tile.HEAT);
        case FAN->new Wake(.62,.021,.029,.035,141,Tile.FEATHER_TRACE);
    };}
    private static Wake batteryWake(boolean cannon){return cannon
            ?new Wake(3.55,.024,.099,.18,220,Tile.HEAT)
            :new Wake(5.2,.23,.186,.096,159,Tile.DUST);}

    static boolean finite(Vec3 p){return p!=null&&Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}
    private static boolean movable(Vec3 p){return finite(p)&&p.lengthSqr()>1e-8&&p.lengthSqr()<64;}
    static Basis basis(Vec3 direction){
        if(!finite(direction) || direction.lengthSqr()<1e-8 || !Double.isFinite(direction.lengthSqr()))return null;
        var forward=direction.normalize();
        var ref=Math.abs(forward.y)<.965?new Vec3(0,1,0):new Vec3(1,0,0);
        var right=ref.cross(forward).normalize();
        return new Basis(right,forward.cross(right).normalize(),forward);
    }

    static Basis arrowBasis(Vec3 packet,Vec3 observed,float yaw,float pitch,boolean grounded){
        if(!grounded){
            if(movable(observed)&&(!movable(packet)||observed.normalize().dot(packet.normalize())<.84))return basis(observed);
            if(movable(packet))return basis(packet);
        }
        if(!Float.isFinite(yaw)||!Float.isFinite(pitch))return null;
        double yr=Math.toRadians(yaw),pr=Math.toRadians(pitch);
        return basis(new Vec3(Math.sin(yr)*Math.cos(pr),Math.sin(pr),Math.cos(yr)*Math.cos(pr)));
    }

    /** Exact center from SiegeBallistics, using the derivative of that same parabola.
      * The one-sided second-order derivative remains exact at launch and the terminal point. */
    static FlightPose pose(SiegeBallistics path,double age){
        if(!Double.isFinite(age)||age<0||age>path.duration()||!finite(path.origin())||!finite(path.target()))return null;
        var center=path.at(age);
        var direction=age<STEP
                ? path.at(age+STEP).scale(4).subtract(path.at(age+2*STEP)).subtract(center.scale(3))
                : age>path.duration()-STEP
                  ? center.scale(3).subtract(path.at(age-STEP).scale(4)).add(path.at(age-2*STEP))
                  : path.at(age+STEP).subtract(path.at(age-STEP));
        var b=basis(direction);
        // Keep shell roll steady near the parabola's vertical axis: its horizontal
        // travel direction is constant, unlike the derivative's vertical component.
        var horizontal=path.target().subtract(path.origin()).multiply(1,0,1);
        if(b!=null && horizontal.lengthSqr()>1e-8){
            var right=new Vec3(0,1,0).cross(horizontal).normalize();
            b=new Basis(right,b.forward.cross(right).normalize(),b.forward);
        }
        return b==null||!finite(center)?null:new FlightPose(center,b);
    }

    static void emit(SiegeBallistics flight,double age,int detail,boolean trail,Sink out){
        var root=pose(flight,age);
        if(root==null)return;
        if(!trail){for(var part:body(flight.cannon()))part(out,part,root.center,root.basis);return;}
        if(age<.02)return;
        var wake=batteryWake(flight.cannon());
        int n=Math.clamp(detail+3,3,5);
        var centres=new ArrayList<FlightPose>();
        double window=Math.min(wake.ticks,age);
        // Every tail section lives on the exact parabola at an earlier time.
        for(int i=0;i<=n;i++){
            double t=age-window*(1-i/(double)n);
            var p=pose(flight,Math.max(0,t));
            if(p==null)return;
            centres.add(new FlightPose(p.center.subtract(p.basis.forward.scale(flight.cannon()?.55:.47)),p.basis));
        }
        wake(out,centres,wake);
    }

    static void emitArrow(SiegeArrowVisual style,Basis axis,double speed,boolean grounded,boolean trail,Sink out){
        if(axis==null)return;
        if(!trail){for(var part:body(style))part(out,part,Vec3.ZERO,axis);return;}
        if(grounded||!Double.isFinite(speed)||speed<.10)return;
        var w=arrowWake(style);
        double length=Math.clamp(speed*w.ticks,.42,2.1);
        var positions=new ArrayList<FlightPose>();
        for(int i=0;i<=3;i++) positions.add(new FlightPose(axis.forward.scale(-.40-length*(1-i/3.0)),axis));
        wake(out,positions,w);
    }

    private static void part(Sink out,Part part,Vec3 center,Basis angles){
        for(var f:part.faces){
            var v=part.vertices;
            var a=center.add(angles.at(v.get(f.a)));var b=center.add(angles.at(v.get(f.b)));
            var c=center.add(angles.at(v.get(f.c)));var d=center.add(angles.at(v.get(f.d)));
            var normal=b.subtract(a).cross(c.subtract(a)).normalize();
            double lighting=.59+.41*Math.max(0,normal.dot(LIGHT));
            int lum=(int)(255*lighting);
            face(out,a,b,c,d,f.tile,0xFF000000|lum<<16|lum<<8|lum,0xFF000000|lum<<16|lum<<8|lum);
        }
    }
    private static void wake(Sink out,List<FlightPose> centres,Wake w){
        int n=centres.size()-1;
        var previous=ring(centres.getFirst(),w.rear);
        wakeCap(out,previous,w.tile,0,true);
        for(int i=1;i<=n;i++){
            double t=i/(double)n;
            double radius=t<.5?w.rear+(w.middle-w.rear)*t*2:w.middle+(w.front-w.middle)*(t-.5)*2;
            var next=ring(centres.get(i),radius);
            int alpha0=(int)(w.alpha*Math.pow((i-1)/(double)n,1.42));
            int alpha1=(int)(w.alpha*Math.pow(t,1.42));
            for(int j=0;j<6;j++){
                int k=(j+1)%6;
                face(out,previous[j],previous[k],next[k],next[j],w.tile,alpha0<<24|0xFFFFFF,alpha1<<24|0xFFFFFF);
            }
            previous=next;
        }
        wakeCap(out,previous,w.tile,w.alpha,false);
    }
    private static void wakeCap(Sink out,Vec3[] ring,Tile tile,int alpha,boolean rear){
        int color=alpha<<24|0xFFFFFF;
        for(int i=1;i<4;i+=2){
            if(rear)face(out,ring[0],ring[i+2],ring[i+1],ring[i],tile,color,color);
            else face(out,ring[0],ring[i],ring[i+1],ring[i+2],tile,color,color);
        }
    }
    private static Vec3[] ring(FlightPose p,double radius){
        var r=new Vec3[6];
        for(int j=0;j<6;j++){
            double angle=2*Math.PI*j/6;
            r[j]=p.center.add(p.basis.at(new Vec3(Math.cos(angle)*radius,Math.sin(angle)*radius,0)));
        }
        return r;
    }
    private static void face(Sink out,Vec3 a,Vec3 b,Vec3 c,Vec3 d,Tile tile,int color0,int color1){
        var normal=b.subtract(a).cross(c.subtract(a));
        if(!finite(normal)||normal.lengthSqr()<1e-12)return;
        out.face(new Vertex(a,tile.u(0),tile.v(1),color0),new Vertex(b,tile.u(1),tile.v(1),color0),
                new Vertex(c,tile.u(1),tile.v(0),color1),new Vertex(d,tile.u(0),tile.v(0),color1),normal.normalize());
    }
}
