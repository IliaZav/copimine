package me.copimine.fabric;

import java.util.HashSet;
import java.util.Set;

/** Bounded, deterministic search. Safety checks belong to the runtime probe. */
final class SiegePlacement {
    private static final int ANGLES=12;
    private static final int[] HEIGHTS={0,1,-1,2,-2,3,-3,4,-4,5,-5,6,-6,7,-7,8,-8,9,-9,10,-10};
    private static final double[] RINGS={.56,.48,.40,.65,.31};
    record Site(int x,int y,int z) {}
    interface Probe { boolean accepts(Site site); }

    static boolean find(double cx,double cz,int radius,int arenaY,int ramY,int stage,int attempt,Probe probe){
        double distance=Math.min(26,radius*.56)*RINGS[attempt%RINGS.length]/RINGS[0];
        Set<Site> tried=new HashSet<>();
        var columns=new Site[ANGLES];
        for(int i=0;i<ANGLES;i++){
            // Keep the original rhythm on flat terrain, try nearby headings first.
            double angle=stage*2.399963+(i%2==0?1:-1)*((i+1)/2)*Math.PI/6+attempt*.17;
            int x=(int)Math.floor(cx+distance*Math.cos(angle));
            int z=(int)Math.floor(cz+distance*Math.sin(angle));
            if(trySite(tried,probe,x,ramY,z))return true;
            columns[i]=new Site(x,arenaY,z);
        }
        // A charge stays level. Prefer every site on the ram’s plane before
        // considering a high/low terrace where players must bait from elsewhere.
        for(int offset:HEIGHTS)for(var column:columns)
            if(trySite(tried,probe,column.x(),arenaY+offset,column.z()))return true;
        return false;
    }

    private static boolean trySite(Set<Site> tried,Probe probe,int x,int y,int z) {
        var site=new Site(x,y,z);
        return tried.add(site)&&probe.accepts(site);
    }
}
