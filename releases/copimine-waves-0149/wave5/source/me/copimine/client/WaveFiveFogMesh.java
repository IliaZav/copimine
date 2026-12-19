package me.copimine.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A floor wake and low, sheet-like charcoal roll, never a camera-space fog effect. */
public final class WaveFiveFogMesh {
    public static final int CLEAR=0,SUSPEND=1,COMBAT=2,WARN=3,LIVE=4,RECOVER=5;
    public static final int BANK_CINDER=0,BANK_PLUM=1,BANK_VEIL=2,JADE_FLOOR=3,
            JADE_UP=4,BRASS=5,ICE=6,FLECK=7;
    public static final int FOG=0,GUIDE=1,AIR=2;
    public static final int NORMAL_LIMIT=1800,LOW_LIMIT=1100;
    private static final double TAU=Math.PI*2;
    private WaveFiveFogMesh(){}

    public record P(double x,double y,double z){
        public P minus(P p){return new P(x-p.x,y-p.y,z-p.z);}
        public P cross(P p){return new P(y*p.z-z*p.y,z*p.x-x*p.z,x*p.y-y*p.x);}
        public double lengthSqr(){return x*x+y*y+z*z;}
    }
    public record Refuge(int x,int z,int floor16,int ceiling16,int side){}
    public record Bank(int x,int z,int width,int depth,int floor16,int ceiling16){}
    public record Scene(int stage,double age,int ticks,int flags,long seed,int anchorX,int anchorZ,
                        List<Refuge> refuges,List<Bank> banks){}
    private record Located(int i,double distance){}
    public record Face(P a,P b,P c,P d,int owner,boolean refuge,int layer,int tile,int rgba){
        public List<P> points(){return List.of(a,b,c,d);}
        public double distance(P p){
            double dx=(a.x+b.x+c.x+d.x)*.25-p.x;
            double dy=(a.y+b.y+c.y+d.y)*.25-p.y;
            double dz=(a.z+b.z+c.z+d.z)*.25-p.z;
            return dx*dx+dy*dy+dz*dz;
        }
    }

    public static List<Face> sample(Scene scene,boolean low,P camera){
        if(scene==null||camera==null||!Double.isFinite(camera.lengthSqr())||!Double.isFinite(scene.age)
                ||scene.age<0||scene.age>=scene.ticks||scene.stage<WARN||scene.stage>RECOVER
                ||scene.stage==RECOVER&&scene.age>=28
                ||scene.refuges==null||scene.banks==null||scene.refuges.size()>12||scene.banks.size()>256)return List.of();
        double fade=scene.stage==RECOVER?1-ease(1,27,scene.age):1;
        double fogStrength=scene.stage==WARN?.28+.13*ease(3,40,scene.age):
                scene.stage==LIVE?.83+.17*ease(0,12,scene.age):.72*fade;
        double guideStrength=scene.stage==WARN?1:scene.stage==LIVE?1-.6*ease(65,118,scene.age):.72*fade;
        int limit=low?LOW_LIMIT:NORMAL_LIMIT;
        ArrayList<Face> out=new ArrayList<>(low?600:1000);
        for(int i=0;i<scene.refuges.size();i++){
            var refuge=scene.refuges.get(i);
            if(valid(refuge))guide(out,i,refuge,fade,guideStrength,scene.stage,low,camera);
        }
        ArrayList<Located> priority=new ArrayList<>(scene.banks.size());
        for(int i=0;i<scene.banks.size();i++){
            var bank=scene.banks.get(i);
            if(!valid(bank)||!exposed(bank,scene.refuges))continue;
            // Measure against the real bank bounds, not its center. The
            // player's own bank must retain its low floor wake at distance 0.
            double dx=Math.max(0,Math.max(bank.x-camera.x,camera.x-bank.x-bank.width));
            double dz=Math.max(0,Math.max(bank.z-camera.z,camera.z-bank.z-bank.depth));
            double floor=bank.floor16/16.0;
            double dy=Math.max(0,Math.max(floor-camera.y,camera.y-(floor+1.6)));
            double distance=Math.sqrt(dx*dx+dz*dz+dy*dy);
            if(distance<48)priority.add(new Located(i,distance));
        }
        priority.sort(Comparator.comparingDouble(Located::distance).thenComparingInt(Located::i));
        for(var item:priority){
            if(out.size()+9>limit)break;
            double visibility=fogStrength*(1-ease(26,48,item.distance));
            if(visibility<.022)continue;
            var bank=scene.banks.get(item.i);
            long seed=scene.seed^((long)bank.x-scene.anchorX)*4357703544722667091L
                    ^((long)bank.z-scene.anchorZ)*2047365380309298741L^(long)bank.floor16;
            bank(out,item.i,bank,seed,scene.age,item.distance,visibility,low,scene.stage);
        }
        return List.copyOf(out);
    }

    private static boolean validXY(int x,int z){return Math.abs((long)x)<30_000_000L&&Math.abs((long)z)<30_000_000L;}
    private static boolean validY(int floor,int ceil){return floor>=Short.MIN_VALUE&&ceil<=32768&&ceil-floor>=2;}
    private static boolean valid(Refuge r){return r!=null&&validXY(r.x,r.z)&&validY(r.floor16,r.ceiling16)&&r.side>=1&&r.side<=3;}
    private static boolean valid(Bank b){return b!=null&&validXY(b.x,b.z)&&validY(b.floor16,b.ceiling16)
            &&b.width>=1&&b.width<=4&&b.depth>=1&&b.depth<=4;}
    static boolean exposed(Bank b,List<Refuge> refuges){
        for(var s:refuges)if(valid(s)&&b.x<s.x+s.side&&b.x+b.width>s.x&&b.z<s.z+s.side&&b.z+b.depth>s.z
                &&b.floor16<s.ceiling16&&b.ceiling16>s.floor16)return false;
        return true;
    }
    private static double ease(double a,double b,double x){double t=Math.max(0,Math.min(1,(x-a)/(b-a)));return t*t*(3-2*t);}
    private static double rnd(long n){
        n=(n^(n>>>30))*0xbf58476d1ce4e5b9L;n=(n^(n>>>27))*0x94d049bb133111ebL;
        return ((n^(n>>>31))>>>11)*0x1.0p-53;
    }
    private static void face(List<Face> out,P a,P b,P c,P d,int owner,boolean guide,int layer,int tile,int rgb,double opacity){
        int alpha=(int)Math.round(Math.max(0,Math.min(255,opacity)));
        if(alpha>0&&b.minus(a).cross(c.minus(a)).lengthSqr()>1e-10)
            out.add(new Face(a,b,c,d,owner,guide,layer,tile,(alpha<<24)|rgb));
    }
    private static P guideP(Refuge r,int edge,double t,double inset,double y){
        double q=.025+t*(r.side-.05), far=r.side-inset;
        return switch(edge){
            case 0->new P(r.x+q,y,r.z+inset);
            case 1->new P(r.x+far,y,r.z+q);
            case 2->new P(r.x+r.side-q,y,r.z+far);
            default->new P(r.x+inset,y,r.z+r.side-q);
        };
    }
    private static void guide(List<Face> out,int i,Refuge r,double fade,double cue,int stage,boolean low,P camera){
        double floor=r.floor16/16.0,cap=r.ceiling16/16.0-.024;
        if(cap-floor<.06||fade<.025)return;
        double y=floor+.026,y2=Math.min(cap,y+.021);
        double rim=.102+.016*r.side;
        for(int edge=0;edge<4;edge++){
            // Verdigris on the actual marked edge, plus short bronze corner pins.
            face(out,guideP(r,edge,0,.024,y),guideP(r,edge,1,.024,y),guideP(r,edge,1,rim,y),guideP(r,edge,0,rim,y),
                    i,true,GUIDE,JADE_FLOOR,0x86a889,fade*(128+54*cue));
            face(out,guideP(r,edge,.035,rim+.014,y2),guideP(r,edge,.20,rim+.014,y2),guideP(r,edge,.20,rim+.069,y2),guideP(r,edge,.035,rim+.069,y2),
                    i,true,GUIDE,BRASS,0x9b8059,fade*(88+48*cue));
            var corner=guideP(r,edge,.075,.105,floor+.055);
            double distance=Math.sqrt(corner.minus(camera).lengthSqr());
            double height=Math.min(cap-corner.y,stage==WARN?1.12:.53);
            double alpha=cue*(1-ease(32,58,distance))*135;
            if(height<.10||alpha<4)continue;
            face(out,new P(corner.x-.042,corner.y,corner.z),new P(corner.x+.042,corner.y,corner.z),
                    new P(corner.x+.019,corner.y+height,corner.z),new P(corner.x-.019,corner.y+height,corner.z),
                    i,true,GUIDE,JADE_UP,0x88aa91,alpha);
            if(!low)face(out,new P(corner.x,corner.y,corner.z-.042),new P(corner.x,corner.y,corner.z+.042),
                    new P(corner.x,corner.y+height,corner.z+.018),new P(corner.x,corner.y+height,corner.z-.018),
                    i,true,GUIDE,JADE_UP,0x7d9d89,alpha*.8);
        }
    }
    private static P local(Bank b,boolean xAxis,double u,double v,double y){
        return xAxis?new P(b.x+u*b.width,y,b.z+v*b.depth):new P(b.x+v*b.width,y,b.z+u*b.depth);
    }
    private static void bank(List<Face> out,int i,Bank b,long seed,double age,double distance,double visibility,boolean low,int stage){
        final double floor=b.floor16/16.0,available=b.ceiling16/16.0-floor-.026;
        if(available<.09)return;
        boolean xAxis=rnd(seed)>.52;
        double flow=TAU*(age/(88+35*rnd(seed+4))+rnd(seed+2));
        double y1=floor+Math.min(.032,available*.21),y2=floor+Math.min(.063,available*.38);
        // Broad low sheet is all that survives right under the camera. It
        // cannot form an opaque vertical card, even when looking straight down.
        face(out,local(b,xAxis,.022,.12,y1),local(b,xAxis,.972,.068,y1),
                local(b,xAxis,.982,.90,y2),local(b,xAxis,.019,.96,y2),i,false,FOG,BANK_VEIL,0x7b7980,visibility*61);
        double roll=visibility*ease(.62,2.7,distance);
        double height=Math.min(available,stage==WARN?.73:1.28);
        if(roll<.028||height<.13)return;
        double[] along={.025,.30,.67,.974};
        P[] front=new P[4],ridge=new P[4],back=new P[4];
        for(int j=0;j<4;j++){
            double v=.49+.119*Math.sin(flow*.73+j*.96)+.044*(rnd(seed+14+j)-.5);
            double span=(j==0||j==3?.22:.36)+.030*Math.sin(flow+j*1.12);
            double crest=(j==0||j==3?.21:.62)+.12*Math.sin(flow+j*1.14)+.13*rnd(seed+22+j);
            front[j]=local(b,xAxis,along[j],Math.max(.018,v-span),y1);
            back[j]=local(b,xAxis,along[j],Math.min(.982,v+span),y2);
            ridge[j]=local(b,xAxis,along[j],v,floor+height*Math.max(.065,Math.min(.925,crest)));
        }
        for(int j=0;j<3;j++){
            face(out,front[j],front[j+1],ridge[j+1],ridge[j],i,false,FOG,j==1?BANK_PLUM:BANK_CINDER,0x8e848b,roll*(94+9*j));
            face(out,ridge[j],ridge[j+1],back[j+1],back[j],i,false,FOG,j==1?BANK_VEIL:BANK_PLUM,0x837980,roll*(90+6*j));
        }
        if(!low&&distance<19&&stage!=RECOVER&&rnd(seed+12)>.42){
            double drift=.052*Math.sin(flow*.68);
            face(out,local(b,xAxis,.22,.30+drift,floor+height*.24),local(b,xAxis,.83,.43+drift,floor+height*.49),
                    local(b,xAxis,.86,.54+drift,floor+height*.54),local(b,xAxis,.22,.38+drift,floor+height*.39),
                    i,false,FOG,BANK_VEIL,0x968d91,roll*43);
        }
    }
}
