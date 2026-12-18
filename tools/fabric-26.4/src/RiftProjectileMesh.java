package me.copimine.client;

import java.util.ArrayList;
import java.util.List;

/** Pure finite geometry and presentation rules for the tracked Rift projectile. */
final class RiftProjectileMesh {
    record Point(double x,double y,double z) {
        Point add(Point p){return new Point(x+p.x,y+p.y,z+p.z);}
        Point sub(Point p){return new Point(x-p.x,y-p.y,z-p.z);}
        Point scale(double n){return new Point(x*n,y*n,z*n);}
        double dot(Point p){return x*p.x+y*p.y+z*p.z;}
        Point cross(Point p){return new Point(y*p.z-z*p.y,z*p.x-x*p.z,x*p.y-y*p.x);}
        double lengthSquared(){return dot(this);}
        boolean finite(){return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z);}
        Point unit(){return scale(1.0/Math.sqrt(lengthSquared()));}
    }

    /** Local +Z points into the hit, local -Z is the tail; never camera-facing. */
    record Basis(Point right,Point up,Point forward) {
        Point transform(Point p) {
            return new Point(right.x*p.x+up.x*p.y+forward.x*p.z,
                    right.y*p.x+up.y*p.y+forward.y*p.z,
                    right.z*p.x+up.z*p.y+forward.z*p.z);
        }
    }

    record Vertex(Point point,int argb) {}
    record Quad(int a,int b,int c,int d,Point normal,double tone) {}
    record Mesh(List<Vertex> vertices,List<Quad> faces) {
        Mesh{vertices=List.copyOf(vertices);faces=List.copyOf(faces);}
    }
    private record Ring(double z,double radius,int argb) {}

    enum Kind {
        OBELISK(spindle(8,1,1, 0,
                        ring(-.49,.044,0xFF542216),ring(-.31,.148,0xFF9B421C),
                        ring(-.06,.247,0xFFE48B35),ring(.13,.239,0xFFFFBD59),
                        ring(.30,.145,0xFFFFD66E),ring(.43,.043,0xFFFFF1B9)),
                wake(.84,.104,0xF8892B)),
        REFLECTED(spindle(8,.99,.90,Math.PI/8,
                        ring(-.43,.052,0xFF16546A),ring(-.22,.144,0xFF2589A5),
                        ring(.01,.195,0xFF32C7CA),ring(.14,.213,0xFF71F0E7),
                        ring(.30,.143,0xFFA8FFF3),ring(.49,.026,0xFFE4FFFE)),
                wake(1.05,.096,0x62F8F1)),
        SPEAR(spindle(6,1,.54,0,
                        ring(-.65,.048,0xFF3C2867),ring(-.42,.061,0xFF6A49AD),
                        ring(-.04,.061,0xFFA88AEF),ring(.04,.152,0xFFD8BCFF),
                        ring(.15,.130,0xFFEBDBFF),ring(.67,.017,0xFFF9F2FF)),
                wake(1.13,.052,0xAE89FF)),
        CHEST(spindle(10,1,.96,Math.PI/10,
                        ring(-.53,.08,0xFF291B51),ring(-.36,.213,0xFF52328E),
                        ring(-.18,.337,0xFF7C49CB),ring(.10,.368,0xFFB278F8),
                        ring(.29,.299,0xFFD5A9FD),ring(.48,.069,0xFFF1DEFF)),
                wake(.96,.162,0xAE6CFF)),
        FAN(spindle(8,1,.52,0,
                        ring(-.46,.027,0xFF522247),ring(-.28,.070,0xFF9B3D84),
                        ring(-.10,.211,0xFFE482CA),ring(.07,.184,0xFFF2A5E6),
                        ring(.21,.111,0xFFDC91EE),ring(.53,.019,0xFFFFE6FC)),
                wake(.79,.089,0xEE7DC5));

        final Mesh hull;
        final Mesh trail;
        Kind(Mesh hull,Mesh trail){this.hull=hull;this.trail=trail;}
    }

    // To classify the Guardian variants without a new packet field, these
    // disjoint ranges reflect GuardianProjectilePattern.lock's .44/.55.
    static Kind identify(int owner,int target,Point received,Point moved,Kind guardianHint,Kind previous) {
        if(owner<=0)return null; // metadata has not reached this client yet
        if(owner==target)return Kind.REFLECTED;
        if(target==0)return Kind.SPEAR;
        if(target>0)return Kind.OBELISK;
        if(previous==Kind.CHEST||previous==Kind.FAN)return previous;
        var style=guardianSpeed(received);
        if(style!=null)return style;
        if(guardianHint==Kind.CHEST||guardianHint==Kind.FAN)return guardianHint;
        return guardianSpeed(moved);
    }
    private static Kind guardianSpeed(Point v) {
        if(!motion(v))return null;
        double squared=v.lengthSquared();
        if(squared>=.419*.419 && squared<=.461*.461)return Kind.FAN;
        if(squared>=.527*.527 && squared<=.573*.573)return Kind.CHEST;
        return null;
    }
    private static boolean motion(Point p) {
        if(p==null||!p.finite())return false;
        double squared=p.lengthSquared();
        return squared>1e-8 && squared<2.25; // ignore spawn jumps/teleports, never invent a direction
    }
    private static boolean usableAim(Point p) {
        return p!=null&&p.finite()&&p.lengthSquared()>1e-8&&p.lengthSquared()<=1024*1024;
    }

    static Basis basis(Point received,Point moved,Point reflectedAim,Basis last) {
        Point heading=null;
        if(motion(received))heading=received.unit();
        if(motion(moved)){
            var sampled=moved.unit();
            // The position stream is authoritative if interpolation diverges from a stale motion packet.
            if(heading==null||heading.dot(sampled)<.83)heading=sampled;
        }
        // Reflection retargets the existing owner. That identity may arrive a tick
        // before movement reverses; don't leave a backwards ribbon across the turn.
        if(usableAim(reflectedAim)){
            var aim=reflectedAim.unit();
            if(heading==null||heading.dot(aim)<.85)heading=aim;
        }
        if(heading==null)return last;
        // Transport the last roll across the turn instead of snapping axes as
        // the shot crosses a steep pitch. A sharp reflection still reverses +Z.
        var transported=last==null?null:last.right.sub(heading.scale(last.right.dot(heading)));
        Point right;
        if(transported!=null && transported.finite() && transported.lengthSquared()>.0064)right=transported.unit();
        else {
            var reference=Math.abs(heading.y)<.96?new Point(0,1,0):new Point(1,0,0);
            right=reference.cross(heading).unit();
        }
        return new Basis(right,heading.cross(right).unit(),heading);
    }

    private static Mesh wake(double length,double radius,int tint) {
        return spindle(6,1,.76,Math.PI/6,
                ring(-.42-length,radius*.14,tint),
                ring(-.42-length*.71,radius*.42,0x22000000|tint),
                ring(-.42-length*.32,radius*.73,0x65000000|tint),
                ring(-.38,radius,0xAA000000|tint),
                ring(-.24,radius*.7,0xC4000000|tint));
    }
    private static Ring ring(double z,double radius,int argb){return new Ring(z,radius,argb);}

    /** Closed quad manifold with non-zero-radius tips and properly wound flat caps. */
    private static Mesh spindle(int sides,double rx,double ry,double rotation,Ring... rings) {
        var vertices=new ArrayList<Vertex>(sides*rings.length);
        var faces=new ArrayList<Quad>((rings.length-1)*sides+sides-2);
        for(var ring:rings)for(int j=0;j<sides;j++){
            double theta=rotation+2*Math.PI*j/sides;
            vertices.add(new Vertex(new Point(rx*ring.radius*Math.cos(theta),ry*ring.radius*Math.sin(theta),ring.z),ring.argb));
        }
        for(int i=0;i<rings.length-1;i++)for(int j=0;j<sides;j++){
            int lower=i*sides,upper=lower+sides,k=(j+1)%sides;
            face(vertices,faces,lower+j,lower+k,upper+k,upper+j);
        }
        int last=(rings.length-1)*sides;
        for(int j=1;j<sides-2;j+=2){
            face(vertices,faces,0,j+2,j+1,j);
            face(vertices,faces,last,last+j,last+j+1,last+j+2);
        }
        return new Mesh(vertices,faces);
    }

    private static final Point LIGHT=new Point(.38,.84,.38).unit();
    private static void face(List<Vertex> vertices,List<Quad> faces,int a,int b,int c,int d) {
        Point p=vertices.get(a).point;
        var n=vertices.get(b).point.sub(p).cross(vertices.get(d).point.sub(p)).unit();
        double tone=.65+.35*Math.max(0,n.dot(LIGHT));
        faces.add(new Quad(a,b,c,d,n,tone));
    }

    static int light(int argb,double tone,double gain) {
        int a=argb>>>24;
        int r=(int)Math.clamp((argb>>>16&255)*tone*gain,0,255);
        int g=(int)Math.clamp((argb>>>8&255)*tone*gain,0,255);
        int b=(int)Math.clamp((argb&255)*tone*gain,0,255);
        return (a<<24)|(r<<16)|(g<<8)|b;
    }
}
