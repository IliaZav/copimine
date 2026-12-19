package me.copimine.client;

import me.copimine.fabric.GuardianGeyserFrame;
import me.copimine.fabric.GuardianGeyserFrame.Cell;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Block-local, camera-independent geometry. Only announced loaded cells may emit an effect. */
final class GuardianGeyserMesh {
    static final int LOW_BUDGET=1050, FULL_BUDGET=1840;
    private static final double MARK_LIFT=.024;
    static final int WARNING_TILE=0, LIVE_TILE=1, ROCK_TILE=2, CORE_TILE=3,
            ASH_TILE=4, EDGE_TILE=5, FLARE_TILE=6, COOL_TILE=7;
    private static final int[] DX={0,1,0,-1}, DZ={-1,0,1,0};

    record P(double x,double y,double z) {
        P plus(double dx,double dy,double dz){return new P(x+dx,y+dy,z+dz);}
        P minus(P p){return new P(x-p.x,y-p.y,z-p.z);}
        double dist2(P p){double a=x-p.x,b=y-p.y,c=z-p.z;return a*a+b*b+c*c;}
    }
    record Face(P a,P b,P c,P d,int tile,int color,int blockLight,boolean translucent,int rotation) {
        P center(){return new P((a.x+b.x+c.x+d.x)*.25,(a.y+b.y+c.y+d.y)*.25,(a.z+b.z+c.z+d.z)*.25);}
        P normal(){
            var u=b.minus(a);var v=c.minus(a);
            double x=u.y*v.z-u.z*v.y,y=u.z*v.x-u.x*v.z,z=u.x*v.y-u.y*v.x;
            double n=Math.sqrt(x*x+y*y+z*z);
            return n<1e-10?new P(0,1,0):new P(x/n,y/n,z/n);
        }
    }

    private record Column(int x,int z) {}
    private record Cluster(int id,int delay) {}
    record Marked(Cell cell,int edges,int seed){}
    record Plume(Marked base,boolean major,double angle){}
    record Plan(List<Cell> input,List<Marked> cells,List<Plume> plumes) {}

    static int hotTicks(int kind){return GuardianGeyserFrame.hotTicks((byte)kind);}
    static double liveHeight(float rise,double tick){return GuardianGeyserFrame.height(rise,tick);}

    static Plan plan(List<Cell> cells,int kind){
        var input=List.copyOf(cells);
        Map<Column,List<Cell>> byPosition=new HashMap<>();
        for(var c:input)byPosition.computeIfAbsent(new Column(c.x(),c.z()),k->new ArrayList<>(1)).add(c);
        var marks=new ArrayList<Marked>(input.size());
        var clusters=new LinkedHashMap<Cluster,List<Marked>>();
        for(var c:input){
            int edge=0;
            for(int i=0;i<4;i++){
                var neighbors=byPosition.get(new Column(c.x()+DX[i],c.z()+DZ[i]));
                if(neighbors==null || neighbors.stream().noneMatch(n->n.delay()==c.delay()
                        && Math.abs(n.floor()-c.floor())<=.18))edge|=1<<i;
            }
            int seed=hash(c.x(),c.z(),Math.round(c.floor()*16),c.cluster());
            var m=new Marked(c,edge,seed);
            marks.add(m);
            clusters.computeIfAbsent(new Cluster(c.cluster(),c.delay()),k->new ArrayList<>()).add(m);
        }
        var entries=new ArrayList<>(clusters.entrySet());
        entries.sort(Comparator.comparingInt((Map.Entry<Cluster,List<Marked>> a)->a.getKey().delay)
                .thenComparingInt(a->a.getKey().id));
        var plumes=new ArrayList<Plume>();
        for(int i=0;i<entries.size();i++){
            var cluster=entries.get(i).getValue();
            double cx=mean(cluster,true),cz=mean(cluster,false);
            double a=unit(cluster.getFirst().seed)*Math.PI*2;
            if(kind==1 && entries.size()>1){
                var other=entries.get(i+1<entries.size()?i+1:i-1).getValue();
                double dx=mean(other,true)-cx,dz=mean(other,false)-cz;
                if(i==entries.size()-1){dx=-dx;dz=-dz;}
                if(Math.hypot(dx,dz)>.25)a=Math.atan2(dz,dx);
            }
            // Nearest real centre, followed by deterministic farthest-point coverage.
            // No centroid can be placed in a gap, behind a wall or on unannounced terrain.
            var free=new ArrayList<>(cluster);
            free.sort(Comparator.comparingDouble((Marked m)->dist(m,cx,cz))
                    .thenComparingDouble(m->-m.cell.rise()).thenComparingInt(m->m.cell.x()).thenComparingInt(m->m.cell.z()));
            var placed=new ArrayList<Marked>();
            int count=Math.min(kind==2?13:3,kind==2?1+cluster.size()/7:1+cluster.size()/4);
            count=Math.min(count,free.size());
            for(int n=0;n<count;n++){
                int choose=0;
                if(n>0){
                    double best=-1;
                    for(int j=0;j<free.size();j++){
                        var m=free.get(j);
                        double nearest=Double.MAX_VALUE;
                        for(var p:placed)nearest=Math.min(nearest,dist(m,p.cell.x(),p.cell.z()));
                        double score=nearest*.84+Math.min(4,m.cell.rise())*.08+unit(m.seed)*.08;
                        if(score>best){best=score;choose=j;}
                    }
                }
                var m=free.remove(choose);
                placed.add(m);
                plumes.add(new Plume(m,n==0||kind==2&&n<6,a));
            }
        }
        return new Plan(input,List.copyOf(marks),List.copyOf(plumes));
    }

    private static double mean(List<Marked> cells,boolean x){
        double s=0;for(var m:cells)s+=x?m.cell.x():m.cell.z();return s/cells.size();
    }
    private static double dist(Marked m,double x,double z){
        double dx=m.cell.x()-x,dz=m.cell.z()-z;return dx*dx+dz*dz;
    }

    private record Status(int phase,double local,double heat) {}
    private static Status status(GuardianGeyserFrame f,Cell c,double age){
        if(f.state()==3 || age>=f.life())return new Status(3,0,0);
        int start=f.warning()+c.delay();
        double local=age-start;
        // A late packet never animates a new active pulse before the server
        // has actually entered that pulse. Its warning remains on the floor.
        if(f.state()==0 || f.state()==1 && f.age()<start){
            return new Status(0,local,0);
        }
        if(f.state()==1 && local<hotTicks(f.kind())){
            double heat=smooth((local+1)/4)*(1-.28*smooth((local-hotTicks(f.kind())+6)/6));
            return new Status(1,local,heat);
        }
        return new Status(2,Math.max(0,local-hotTicks(f.kind())),0);
    }

    static List<Face> sample(Plan p,GuardianGeyserFrame f,double age,boolean low,P view,Predicate<Cell> loaded){
        if(f.state()==3||age>=f.life()||p.cells.isEmpty())return List.of();
        var out=new ArrayList<Face>(Math.min(low?LOW_BUDGET:FULL_BUDGET,p.cells.size()*3+220));
        var visible=new HashMap<Marked,Status>();
        double maxReach=low?104:128;
        for(var m:p.cells){
            var cell=m.cell;
            double dx=cell.x()+.5-view.x,dz=cell.z()+.5-view.z;
            if(dx*dx+dz*dz>maxReach*maxReach || !loaded.test(cell))continue;
            var state=status(f,cell,age);
            if(state.phase==3)continue;
            visible.put(m,state);
            ground(out,f,m,state);
        }
        int limit=Math.max(out.size(),low?LOW_BUDGET:FULL_BUDGET);
        // Embers and decorative outlines can consume spare budget, never
        // displace any coverage. Even minimum-graphics players see all cells.
        var order=new ArrayList<>(p.plumes);
        order.sort(Comparator.comparingInt((Plume a)->a.major?0:1)
                .thenComparingDouble(a->center(a.base.cell).dist2(view)));
        for(var plume:order){
            var state=visible.get(plume.base);
            if(state==null)continue;
            if(state.phase==1 || state.phase==0&&plume.major&&state.local>=-6){
                body(out,limit,plume,state,f,low);
            } else if(!low&&state.phase==2&&state.local<13&&plume.major){
                ash(out,limit,plume,.32+state.local*.08,.42*(1-state.local/13),false);
            }
        }
        if(!low)for(var m:p.cells){
            var s=visible.get(m);
            if(s==null||s.phase==2||out.size()>=limit)continue;
            for(int i=0;i<4;i++)if((m.edges&(1<<i))!=0&&out.size()<limit)edge(out,m,s,f.kind(),i);
        }
        return out;
    }

    private static P center(Cell c){return new P(c.x()+.5,c.floor(),c.z()+.5);}

    private static void ground(List<Face> out,GuardianGeyserFrame f,Marked m,Status s){
        var c=m.cell;double x=c.x(),z=c.z(),y=c.floor()+MARK_LIFT;
        int tile, tint, light;boolean alpha=false;
        if(s.phase==0){
            tile=WARNING_TILE;
            double fraction=smooth(1+s.local/(f.kind()==1?18:Math.max(11,f.warning())));
            double breath=.53+.47*fraction;
            int base=f.kind()==2?0xd0794e:f.kind()==1?0xca9658:0xc79568;
            tint=argb(1,shade(base,breath));light=5+(int)(4*fraction);
        } else if(s.phase==1){
            tile=LIVE_TILE;
            tint=argb(1,shade(f.kind()==2?0xf9aa71:0xe9a46c,.84+s.heat*.16));
            light=10;
        } else {
            tile=COOL_TILE;
            tint=argb(Math.max(0,.66-s.local*.055),0x9c8170);light=3;alpha=true;
        }
        groundQuad(out,x+.007,z+.007,x+.993,z+.993,y,tile,tint,light,alpha,m.seed&3);
    }

    private static void edge(List<Face> out,Marked m,Status s,int kind,int dir){
        var c=m.cell;double x=c.x(),z=c.z(),y=c.floor()+MARK_LIFT+.009,w=.10;
        int color=argb(.86,s.phase==1?0xf0ad75:kind==2?0xe09660:0xc8a275);
        double x0=x+.013,x1=x+.987,z0=z+.013,z1=z+.987;
        switch(dir){
            case 0->z1=z0+w;
            case 1->x0=x1-w;
            case 2->z0=z1-w;
            case 3->x1=x0+w;
            default->throw new IllegalArgumentException();
        }
        groundQuad(out,x0,z0,x1,z1,y,EDGE_TILE,color,s.phase==1?11:8,true,dir);
    }

    private static void groundQuad(List<Face> out,double x,double z,double X,double Z,double y,
                                   int tile,int tint,int light,boolean alpha,int rotation){
        out.add(new Face(new P(x,y,z),new P(x,y,Z),new P(X,y,Z),new P(X,y,z),tile,tint,light,alpha,rotation));
    }

    private static void body(List<Face> out,int limit,Plume plume,Status s,GuardianGeyserFrame f,boolean low){
        var m=plume.base;var c=m.cell;boolean live=s.phase==1;
        double height=live?liveHeight(c.rise(),Math.max(0,s.local))
                :Math.min(c.rise()*.12,.25)*smooth(1+s.local/6);
        height=Math.min(height,c.rise()-.04);
        if(height<.045)return;
        // Use the full checked height only on major vents; secondary mouths
        // are shorter but the exact active footprint is always fully marked.
        if(!plume.major)height*=f.kind()==2?.68:.55;
        int n=low?5:8;
        if(out.size()+n+2>limit)return;
        var pos=center(c).plus(0,.015,0);
        double angle=plume.angle+unit(m.seed)*.51;
        double radius=live?(plume.major?.435:.338):.372;
        double throat=Math.min(.57,Math.max(.15,height*.19));
        throat=Math.min(height*.52,throat);
        // Broken rim and a heat-crazed dark outer skirt.
        var base=ring(pos,n,angle,radius,0,0,0,m.seed,.076);
        var scallop=ring(pos,n,angle+.16,radius*.79,throat,0,0,m.seed^381,.28);
        int outer=argb(1,live?0xa88872:0x9e8773);
        shell(out,limit,base,scallop,ROCK_TILE,outer,4,false,m.seed);
        if(!live){
            // A small breaking crust, not a damage-coloured column before zero.
            core(out,limit,pos,.14,height*.70,angle,argb(.46,0xca8255),false);
            return;
        }
        double rockRise=Math.min(height*.60,plume.major?Math.max(.425,height*.39):.58);
        if(rockRise>throat+.06&&out.size()+n<=limit){
            var pieces=ring(pos,n,angle+.13,radius*.58,rockRise,.025*Math.cos(angle),.025*Math.sin(angle),
                    m.seed^949331,.24);
            var ridge=ring(pos,n,angle+.08,radius*.76,throat*.79,0,0,m.seed^6361,.16);
            shell(out,limit,ridge,pieces,ROCK_TILE,argb(.89,0xb08d73),5,false,m.seed^577);
        }
        // Layered non-billboard flame; both shell and two intersecting
        // ribbons remain inside the column and under the certified ceiling.
        double phase=s.local*.16+unit(m.seed)*6.283;
        double top=height*.985, mid=top*.63;
        double bow=.035*Math.sin(phase);
        P middle=pos.plus(Math.cos(angle)*bow,mid,Math.sin(angle)*bow);
        var hot0=ring(pos,n,angle,radius*.52,throat*.43,0,0,m.seed,.08);
        var hot1=ring(middle,n,angle+.28,radius*.46,0,0,0,m.seed^9001,.13);
        var hot2=ring(pos,n,angle-.29,radius*.26,top,-Math.cos(angle)*bow,-Math.sin(angle)*bow,m.seed^482,.09);
        int c1=argb(.76,f.kind()==2?0xffba78:0xffbd81);
        int c2=argb(.67,f.kind()==2?0xe08456:0xc98860);
        shell(out,limit,hot0,hot1,CORE_TILE,c1,10,true,m.seed^339);
        shell(out,limit,hot1,hot2,CORE_TILE,c2,9,true,m.seed^376091);
        core(out,limit,pos,plume.major?.245:.178,top*.94,angle,argb(.81,0xffd69a),true);
        if(!low&&plume.major&&s.local>3){
            ash(out,limit,plume,Math.min(height*.91,top*.59+.06*Math.sin(phase)),.57,true);
        }
    }

    private static P[] ring(P around,int n,double angle,double radius,double height,double xOffset,double zOffset,
                            int seed,double jagged){
        var points=new P[n];
        for(int i=0;i<n;i++){
            double a=angle+i*2*Math.PI/n;
            double r=radius*(.86+.14*unit(hash(i,seed,0,347)));
            double h=height*(1-jagged*unit(hash(seed,i,120,67)));
            points[i]=around.plus(Math.cos(a)*r+xOffset,h,Math.sin(a)*r+zOffset);
        }
        return points;
    }
    private static void shell(List<Face> out,int limit,P[] a,P[] b,int tile,int color,int light,boolean clear,int seed){
        for(int i=0;i<a.length&&out.size()<limit;i++){
            int next=(i+1)%a.length;
            float lightShade=(float)(.65+.35*unit(hash(i,seed,42,19)));
            out.add(new Face(a[i],b[i],b[next],a[next],tile,multiply(color,lightShade),light,clear,tile==ROCK_TILE&&i%3==0?2:0));
        }
    }

    private static void core(List<Face> out,int limit,P pos,double rad,double h,double dir,int tint,boolean live){
        for(int i=0;i<2&&out.size()+2<=limit;i++){
            double a=dir+i*1.57079632679, dx=Math.cos(a)*rad,dz=Math.sin(a)*rad;
            var p=pos.plus(-dx,h*.11,-dz);var q=pos.plus(dx,h*.13,dz);
            var r=pos.plus(dx*.35,h*.91,dz*.46);var s=pos.plus(-dx*.28,h,-dz*.42);
            int tile=live?FLARE_TILE:CORE_TILE;
            out.add(new Face(p,s,r,q,tile,tint,live?11:7,true,0));
            out.add(new Face(q,r,s,p,tile,tint,live?11:7,true,0));
        }
    }

    private static void ash(List<Face> out,int limit,Plume plume,double h,double opacity,boolean heated){
        var c=plume.base.cell;double available=c.rise();
        if(h>=available||out.size()+6>limit||opacity<=0)return;
        var center=center(c).plus(0,.017,0);
        int n=6,seed=plume.base.seed;
        double b=Math.min(h,available*.82),top=Math.min(available-.03,b+.43);
        if(top-b<.04)return;
        // A lopsided six-sided shoal of soot, not a camera-facing smoke sheet.
        var a=ring(center,n,plume.angle+.4,.22,b,.017,-.015,seed^9343,.21);
        var e=ring(center,n,plume.angle+.7,.35,top,-.012,.013,seed^2221,.20);
        shell(out,limit,a,e,ASH_TILE,argb(opacity,heated?0x8c766b:0x807068),3,true,seed);
    }

    private static double smooth(double t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
    private static int hash(int x,int y,int z,int q){
        int a=x*0x85ebca6b ^ y*0xc2b2ae35 ^ z*0x27d4eb2f ^ q*0x9e3779b9;
        a^=a>>>16;a*=0x7feb352d;a^=a>>>15;a*=0x846ca68b;return a^(a>>>16);
    }
    private static double unit(int seed){return (seed&0x7fffffff)/2147483648.0;}
    private static int argb(double alpha,int rgb){return (int)Math.round(Math.clamp(alpha,0,1)*255)<<24|rgb;}
    private static int shade(int rgb,double s){return Math.clamp((int)((rgb>>16&255)*s),0,255)<<16
        |Math.clamp((int)((rgb>>8&255)*s),0,255)<<8|Math.clamp((int)((rgb&255)*s),0,255);}
    private static int multiply(int c,double v){return c&0xff000000|shade(c&0xffffff,v);}
    private GuardianGeyserMesh(){}
}
