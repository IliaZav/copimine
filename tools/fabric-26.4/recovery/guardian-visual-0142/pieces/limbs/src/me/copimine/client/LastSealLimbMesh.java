package me.copimine.client;

import net.minecraft.world.phys.Vec3;

/** Six contiguous sections driven only by the original IV render state. */
final class LastSealLimbMesh {
    static final int JOINTS=6;
    static final double GRIP_COLLAR_RADIUS=.70;
    static final double GRIP_COLLAR_HEIGHT=1.55;
    record Input(int role,double growth,double bend,double dx,double dz,double height,Vec3 grip,double age,
                 double distanceSq) {}
    record Ring(double u,Vec3 center,Vec3 tangent,Vec3 normal,Vec3 side,double radius) {}
    @FunctionalInterface interface Sink {
        void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double u0,double v0,double u1,double v1,int tint);
    }
    static boolean phaseIV(int role){return role>=20&&role<=23;}
    static double filmWidth(double original){return original*1.28;}
    static Vec3 endpoint(Input in) {
        double g=clamp(in.growth,0,1), e=g*g*(3-2*g);
        if(in.role==21){
            var v=in.grip;
            return new Vec3(v.x*g,(v.y>0?v.y:GRIP_COLLAR_HEIGHT)*e,v.z*g);
        }
        double bend=clamp(in.bend,0,1),h=Math.max(0,in.height);
        return new Vec3(in.dx*bend,h*e*(in.role==22?1.12:in.role==23?1.08:1),in.dz*bend);
    }

    static Ring[] rings(Input in) {
        if(!phaseIV(in.role)||!finite(in)||in.growth<=.001)return new Ring[0];
        var end=endpoint(in);
        if(end.lengthSqr()<1.e-6)return new Ring[0];
        int n=JOINTS*(in.distanceSq<=18*18?4:in.distanceSq<=32*32?3:2);
        var rings=new Ring[n+1];
        Vec3 lastNormal=null;
        for(int i=0;i<=n;i++){
            double u=(double)i/n, a=Math.max(0,u-1.0e-4),b=Math.min(1,u+1.0e-4);
            var center=center(in,end,u);
            var tangent=center(in,end,b).subtract(center(in,end,a)).normalize();
            if(tangent.lengthSqr()<.9)tangent=end.normalize();
            Vec3 seed=lastNormal!=null?lastNormal:(Math.abs(tangent.x)>.84?new Vec3(0,0,1):new Vec3(1,0,0));
            var normal=seed.subtract(tangent.scale(seed.dot(tangent))).normalize();
            if(normal.lengthSqr()<.9)normal=tangent.cross(Math.abs(tangent.y)>.8?new Vec3(0,0,1):new Vec3(0,1,0)).normalize();
            var side=tangent.cross(normal).normalize();
            lastNormal=normal;
            rings[i]=new Ring(u,center,tangent,normal,side,radius(in,u));
        }
        return rings;
    }

    private static Vec3 center(Input in,Vec3 end,double u) {
        if(u<=0)return Vec3.ZERO;
        if(u>=1)return end;
        double g=clamp(in.growth,0,1), h=end.horizontalDistance(), sin=Math.sin(Math.PI*u);
        if(in.role==20){
            // Preserve the authoritatively supplied current heading and radial endpoint.
            // Upright anticipation carries a little movement; live part stays over its sweep.
            if(h<.02)return new Vec3(Math.sin(u*2.7-in.age*.08)*.37*sin*g,end.y*u,0);
            double arch=(.21+.53*(1-clamp(in.bend,0,1)))*sin*g;
            return new Vec3(end.x*u,end.y*u+arch,end.z*u);
        }
        if(in.role==21){
            // Upright strikeable base; follow the original synchronized hook position at the tip.
            double lead=u*u*(2.45-1.45*u);
            double curl=.42*g*sin*Math.sin(Math.PI*u);
            if(h<.04)curl*=.1;
            return new Vec3(end.x*lead-(h<.04?0:end.z/h)*curl,
                    end.y*u+.26*g*sin*(h>.04?1:0),end.z*lead+(h<.04?0:end.x/h)*curl);
        }
        double phase=Math.atan2(in.dz,in.dx);
        double bend=.60*g*sin*Math.sin(u*2.15+phase*.6+in.age*.075);
        double curl=.40*g*sin*Math.sin(u*2.6-in.age*.09);
        return new Vec3(end.x*u+Math.cos(phase)*bend-Math.sin(phase)*curl,end.y*u,
                end.z*u+Math.sin(phase)*bend+Math.cos(phase)*curl);
    }

    private static double radius(Input in,double u) {
        double base=switch(in.role){case 20->1.11;case 21->.64;case 22->1.12;default->.96;};
        double g=clamp(in.growth,0,1), end=.047+.033*g;
        double taper=Math.pow(1-u,1.35);
        double joint=.95+.05*Math.cos(2*Math.PI*JOINTS*u);
        return (end+(base-end)*taper*joint)*(.50+.50*Math.sqrt(g));
    }

    static void emit(Input in,Sink sink) {
        var rings=rings(in);
        if(rings.length==0)return;
        int n=rings.length-1, sides=n>=24?10:8;
        var vertices=new Vec3[n+1][sides];
        for(int i=0;i<=n;i++)for(int j=0;j<sides;j++)vertices[i][j]=vertex(in,rings[i],j,sides);
        for(int i=0;i<n;i++)for(int j=0;j<sides;j++){
            int next=(j+1)%sides;
            double v0=.013+.974*i/n,v1=.013+.974*(i+1)/n;
            int collar=in.role==21&&i<Math.max(1,n/5)?0xffc7a69f:0xffe6dbe1;
            sink.quad(vertices[i][j],vertices[i][next],vertices[i+1][next],vertices[i+1][j],
                    (double)j/sides,v0,(double)(j+1)/sides,v1,collar);
        }
        var tip=rings[n].center;
        for(int j=0;j<sides;j++){
            int next=(j+1)%sides;
            sink.quad(vertices[n][j],vertices[n][next],tip,tip,
                    (double)j/sides,.95,(double)(j+1)/sides,.985,0xffd0c0cd);
        }
    }

    private static Vec3 vertex(Input in,Ring q,int index,int sides) {
        double a=2*Math.PI*index/sides, r=q.radius;
        var offset=q.normal.scale(r*Math.cos(a)).add(q.side.scale(r*Math.sin(a)*.87));
        Vec3 p=q.center.add(offset);
        double x=p.x,z=p.z,y=Math.max(0,p.y);
        if(in.role==20) {
            double limit=Math.max(.12,Math.hypot(in.dx,in.dz));
            // While the carrier is actually down, its broad shoulders do not imply
            // more radial reach than the sweeping server arc.
            double d=Math.hypot(x,z);
            if(d>limit){x*=limit/d;z*=limit/d;}
        }
        if(in.role==21 && q.u<=.22) {
            double d=Math.hypot(x,z);
            if(d>GRIP_COLLAR_RADIUS){x*=GRIP_COLLAR_RADIUS/d;z*=GRIP_COLLAR_RADIUS/d;}
            y=Math.min(y,GRIP_COLLAR_HEIGHT);
        }
        return new Vec3(x,y,z);
    }

    private static double clamp(double a,double min,double max){return Math.max(min,Math.min(max,a));}
    private static boolean finite(Input i){
        return i.grip!=null&&Double.isFinite(i.growth+i.bend+i.dx+i.dz+i.height+i.grip.x+i.grip.y+i.grip.z+i.age+i.distanceSq);
    }
    private LastSealLimbMesh(){}
}
