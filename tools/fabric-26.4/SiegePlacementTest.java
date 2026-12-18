package me.copimine.fabric;

import java.util.HashSet;

public final class SiegePlacementTest {
    private static void verify(boolean ok,String name){if(!ok)throw new AssertionError(name);}

    public static void main(String[] args) {
        var tried=new HashSet<SiegePlacement.Site>();
        var flat=new SiegePlacement.Site(22,64,0);
        verify(SiegePlacement.find(.5,.5,40,64,64,0,0,site->{
            tried.add(site);return site.equals(flat);
        }) && tried.size()==1,"flat arena should keep the original position");

        tried.clear();
        // Legal terrace is five steps above the arena center height, beyond
        // the former two-step limit. All other candidates lack a legal floor.
        var terrace=new SiegePlacement.Site(22,69,0);
        verify(SiegePlacement.find(.5,.5,40,64,67,0,0,site->{
            verify(tried.add(site),"duplicate placement probe");
            return site.equals(terrace);
        }),"raised terrace missed");
        verify(tried.contains(new SiegePlacement.Site(22,67,0)),"ram's plane should be tried");

        tried.clear();
        verify(!SiegePlacement.find(-100.5,-100.5,16,64,88,0,2,site->{
            verify(tried.add(site),"duplicate probe at minimum arena size");
            return false;
        }) && tried.size()<=264,"unusable arena must fail safely and with bounded work");

        var near=new SiegePlacement.Site(19,64,3);
        verify(SiegePlacement.find(.5,.5,40,64,64,0,1,near::equals),"retry missed nearer ground");
        System.out.println("SiegePlacementTest OK");
    }
}
