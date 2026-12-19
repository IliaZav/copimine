package me.copimine.fabric.event;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure, bounded Phase II geometry. Candidate cells never become live world blocks. */
final class GuardianGeyserPlan {
    enum Kind {
        NORMAL(0,23,18,4,0,10,3.2,9),
        LINE(1,25,16,6,24,11,3.6,10),
        SUPER(2,50,28,10,0,18,7.0,18);

        final byte id;
        final int warning,hot,recovery,delay,rise,damage;
        final double minRise;
        Kind(int id,int warning,int hot,int recovery,int delay,int rise,double minRise,int damage){
            this.id=(byte)id;this.warning=warning;this.hot=hot;this.recovery=recovery;
            this.delay=delay;this.rise=rise;this.minRise=minRise;this.damage=damage;
        }
        int liveEnd(){return warning+delay+hot;}
        int life(){return liveEnd()+recovery;}
        int escapeSteps(){return (int)Math.floor((warning-3)*.215);}
    }

    record Key(int x,int z) {}
    record Feet(double x,double y,double z) {
        Key key(){return new Key((int)Math.floor(x),(int)Math.floor(z));}
    }
    record Floor(int x,int z,double floor,double rise) {
        Key key(){return new Key(x,z);}
    }
    record Vent(Floor floor,int delay,int cluster) {}
    record Plan(Kind kind,List<Vent> vents,Map<Key,Vent> byCell) {
        Plan(Kind kind,List<Vent> vents){this(kind,List.copyOf(vents),index(vents));}
        private static Map<Key,Vent> index(List<Vent> vents){
            var index=new LinkedHashMap<Key,Vent>();
            for(var vent:vents)if(index.putIfAbsent(vent.floor.key(),vent)!=null)
                throw new IllegalArgumentException("Overlapping geyser cells");
            return Map.copyOf(index);
        }
        int clusterCount(){return (int)vents.stream().map(Vent::cluster).distinct().count();}
    }
    interface Terrain {
        /** Return the actual loaded walkable top and clear ceiling; null for an unusable cell. */
        Floor floor(int x,int z,double nearY,double requestedRise);
        /** A genuine passable .64-wide walking edge between two cardinal adjacent cells. */
        boolean edge(Floor a,Floor b);
    }

    private static final int[][] ADJ={{1,0},{-1,0},{0,1},{0,-1}};
    private static final int[][] OFFSETS={{0,0},{1,0},{0,1},{-1,0},{0,-1},{1,1},{-1,1},{1,-1},{-1,-1}};
    private static final double STEP=.60, DECK=.76;

    static Plan plan(Kind kind,Feet boss,List<Feet> targets,List<Feet> party,Terrain terrain,int sequence){
        if(targets.isEmpty()||party.isEmpty()||party.size()>20)return null;
        return switch(kind){
            case NORMAL->normal(boss,targets,party,terrain,sequence);
            case LINE->line(boss,targets,party,terrain);
            case SUPER->superVent(boss,targets,party,terrain);
        };
    }

    private static Plan normal(Feet boss,List<Feet> targets,List<Feet> party,Terrain t,int sequence){
        var kind=Kind.NORMAL;
        int limit=Math.min(3,targets.size()), width=party.size()>=5 && (sequence&1)==0?4:3;
        var chosen=new ArrayList<Vent>();
        var occupied=new HashSet<Key>();
        for(int i=0;i<targets.size()&&i<6;i++){
            Feet target=targets.get(i);
            Key k=target.key();
            for(var off:OFFSETS){
                var patch=square(k.x+off[0],k.z+off[1],width,boss.y,kind,i,0,t);
                if(patch==null||patch.stream().anyMatch(v->occupied.contains(v.floor.key())))continue;
                var proposed=new ArrayList<>(chosen);proposed.addAll(patch);
                var p=new Plan(kind,proposed);
                if(!escape(p,boss.y,party,t))continue;
                chosen.addAll(patch);for(var v:patch)occupied.add(v.floor.key());
                break;
            }
            if(chosen.size()>=width*width*limit)break;
        }
        return chosen.isEmpty()?null:new Plan(kind,chosen);
    }

    private static Plan line(Feet boss,List<Feet> targets,List<Feet> party,Terrain t){
        var kind=Kind.LINE;
        Feet anchor=targets.getFirst();
        double dx=anchor.x-boss.x,dz=anchor.z-boss.z;
        boolean xMajor=Math.abs(dx)>=Math.abs(dz);
        int sx=xMajor?(dx>=0?1:-1):0,sz=xMajor?0:(dz>=0?1:-1);
        Key k=anchor.key();
        for(int variant=0;variant<3;variant++){
            int shift=variant==0?0:variant==1?1:-1;
            var all=new ArrayList<Vent>();
            for(int i=0;i<5;i++){
                var patch=square(k.x+(i-2)*3*sx+shift*sz,k.z+(i-2)*3*sz+shift*sx,3,
                        boss.y,kind,i,i*6,t);
                if(patch==null)break;
                all.addAll(patch);
            }
            if(all.size()!=45||!connected(all,t))continue;
            var p=new Plan(kind,all);
            if(escape(p,boss.y,party,t))return p;
        }
        return null;
    }

    private static Plan superVent(Feet boss,List<Feet> targets,List<Feet> party,Terrain t){
        Kind kind=Kind.SUPER;
        Feet anchor=targets.getFirst();
        Key k=anchor.key(),mid=new Feet((anchor.x+boss.x)/2,boss.y,(anchor.z+boss.z)/2).key();
        for(Key center:List.of(k,mid)){
            var mask=new ArrayList<Vent>();
            for(int x=center.x-8;x<center.x+8;x++)for(int z=center.z-8;z<center.z+8;z++){
                if(Math.pow(x+.5-center.x,2)+Math.pow(z+.5-center.z,2)>64)continue;
                var floor=hazard(t,x,z,boss.y,kind);
                if(floor!=null)mask.add(new Vent(floor,0,0));
            }
            // Do not turn a blocked super into disconnected patches or a small unannounced substitute.
            if(mask.size()<172||!connected(mask,t))continue;
            var p=new Plan(kind,mask);
            if(escape(p,boss.y,party,t))return p;
        }
        return null;
    }

    private static List<Vent> square(int cx,int cz,int width,double near,Kind kind,int cluster,int delay,Terrain t){
        var out=new ArrayList<Vent>(width*width);
        int loX=cx-width/2,loZ=cz-width/2;
        for(int x=loX;x<loX+width;x++)for(int z=loZ;z<loZ+width;z++){
            var f=hazard(t,x,z,near,kind);
            if(f==null)return null;
            out.add(new Vent(f,delay,cluster));
        }
        return connected(out,t)?out:null;
    }

    private static Floor hazard(Terrain t,int x,int z,double near,Kind kind){
        var f=t.floor(x,z,near,kind.rise);
        if(f==null||!Double.isFinite(f.floor)||!Double.isFinite(f.rise)
            ||Math.abs(f.floor-near)>DECK||f.rise<kind.minRise)return null;
        return f;
    }

    private static boolean connected(List<Vent> vents,Terrain t){
        if(vents.isEmpty())return false;
        var unvisited=new HashMap<Key,Floor>();
        for(var vent:vents)unvisited.put(vent.floor.key(),vent.floor);
        var pending=new ArrayDeque<Floor>();
        var start=vents.getFirst().floor;
        unvisited.remove(start.key());pending.add(start);
        while(!pending.isEmpty()){
            Floor a=pending.remove();
            for(var d:ADJ){
                var k=new Key(a.x+d[0],a.z+d[1]);
                Floor b=unvisited.get(k);
                if(b!=null && walk(a,b,t)){unvisited.remove(k);pending.add(b);}
            }
        }
        return unvisited.isEmpty();
    }

    /** Early geometry changes fail closed. Nothing is relocated after the warning. */
    static boolean revalidate(Plan plan,double deckY,List<Feet> party,Terrain t,int ignitionDelay){
        for(var vent:plan.vents){
            if(vent.delay!=ignitionDelay)continue;
            Floor old=vent.floor, now=hazard(t,old.x,old.z,deckY,plan.kind);
            if(!preserves(old,now))return false;
        }
        return escape(plan,deckY,party,t);
    }

    static boolean preserves(Floor announced,Floor candidate){
        return candidate!=null && Math.abs(announced.floor-candidate.floor)<=.031
            && candidate.rise+1.0e-5>=announced.rise;
    }

    private static boolean escape(Plan p,double deck,List<Feet> targets,Terrain t){
        for(var player:targets){
            Vent hit=p.byCell.get(player.key());
            if(hit==null||player.y<hit.floor.floor-.22||player.y>hit.floor.floor+2.55)continue;
            if(!walkOut(hit.floor,p,deck,t))return false;
        }
        return true;
    }

    private record Step(Floor floor,int depth) {}
    private static boolean walkOut(Floor origin,Plan p,double deck,Terrain t){
        var visited=new HashSet<Key>();var pending=new ArrayDeque<Step>();
        visited.add(origin.key());pending.add(new Step(origin,0));
        int max=p.kind.escapeSteps();
        while(!pending.isEmpty()){
            var q=pending.remove();
            Floor a=q.floor;
            if(!p.byCell.containsKey(a.key())){
                // The outlet must lead somewhere; a single dead-end square is not a refuge.
                for(var d:ADJ){
                    int x=a.x+d[0],z=a.z+d[1];
                    if(p.byCell.containsKey(new Key(x,z)))continue;
                    Floor b=t.floor(x,z,deck,2.0);
                    if(b!=null&&walk(a,b,t))return true;
                }
            }
            if(q.depth>=max)continue;
            for(var d:ADJ){
                int x=a.x+d[0],z=a.z+d[1];
                var key=new Key(x,z);
                if(visited.contains(key))continue;
                Floor b=t.floor(x,z,deck,2.0);
                if(b==null||Math.abs(b.floor-deck)>DECK||!walk(a,b,t))continue;
                if(visited.add(key))pending.add(new Step(b,q.depth+1));
            }
        }
        return false;
    }

    private static boolean walk(Floor a,Floor b,Terrain t){
        return Math.abs(a.floor-b.floor)<=STEP && t.edge(a,b);
    }

    private GuardianGeyserPlan(){}
}
