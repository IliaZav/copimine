package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import static me.copimine.client.WaveFiveFogMesh.*;

public final class WaveFiveGeometryContract {
    private static void must(boolean pass,String failure){if(!pass)throw new AssertionError(failure);}
    public static void main(String[] args){
        var floor=new Bank(0,0,1,1,1024,1064);
        var camera=new P(.5,65.6,.5);
        var near=new Scene(LIVE,22,120,2,731,0,0,List.of(),List.of(floor));
        var feet=sample(near,false,camera);
        must(!feet.isEmpty(),"UNSIGNALLED_NEAR_BANK: original fog hides the authoritative square under the player");
        must(feet.stream().flatMap(f->f.points().stream()).allMatch(p->p.y()>=64&&p.y()<=64.064),"near profile must show low wake, never obstruct the reticle");
        must(!sample(near,true,camera).isEmpty(),"reduced particles still retain mechanically important low layer");
        var protectedObserver=new Scene(LIVE,22,120,0,731,0,0,List.of(),List.of(floor));
        must(sample(protectedObserver,false,camera).equals(feet),"a clear personal exposure flag must not erase the physical cloud");
        double age=WaveFiveFogClock.elapsed((1L<<54)+5,(1L<<54),.25f);
        must(age==5.25,"subtract integer ticks before converting to render age");
        must(WaveFiveFogClock.elapsed(100,101,.25f)<0,"client world time going backwards invalidates age");
        var shelter=new Refuge(0,0,1024,1064,2);
        var signed=new Scene(LIVE,38,120,2,99,0,0,List.of(shelter),List.of(floor,new Bank(4,4,4,4,1032,1052),new Bank(0,0,1,1,1080,1100)));
        var rendered=sample(signed,false,new P(0,66,-4));
        must(rendered.stream().anyMatch(Face::refuge),"muted visible shelter signs retained");
        must(rendered.stream().noneMatch(f->!f.refuge()&&f.owner()==0),"fog cannot cross a certified dry refuge");
        for(var f:rendered)for(var p:f.points()){
            if(f.refuge())must(p.x()>0&&p.x()<2&&p.z()>0&&p.z()<2&&p.y()>=64&&p.y()<66.5,"guide left its measured cell");
            else {var b=signed.banks().get(f.owner());must(p.x()>b.x()&&p.x()<b.x()+b.width()&&p.z()>b.z()&&p.z()<b.z()+b.depth()
                    &&p.y()>=b.floor16()/16.0&&p.y()<b.ceiling16()/16.0,"bank crossed a support/wall/deck boundary");}
        }
        var banks=new ArrayList<Bank>();
        for(int x=-8;x<8;x++)for(int z=-8;z<8;z++)banks.add(new Bank(x*2,z*2,2,2,1024,1056));
        var broad=new Scene(LIVE,60,120,2,513,0,0,List.of(),banks);
        int normal=sample(broad,false,new P(0,65.6,0)).size(),low=sample(broad,true,new P(0,65.6,0)).size();
        must(normal>low&&normal<=NORMAL_LIMIT&&low<=LOW_LIMIT,"enforce scene budget: normal="+normal+" low="+low);
        must(sample(broad,false,new P(0,65.6,0)).equals(sample(broad,false,new P(0,65.6,0))),"deterministic structure for a signed scene");
        must(sample(new Scene(SUSPEND,3,120,2,445,0,0,List.of(shelter),List.of(floor)),false,camera).isEmpty(),"no stale visual after suspension");
        must(sample(new Scene(RECOVER,28,32,2,445,0,0,List.of(shelter),List.of(floor)),false,camera).isEmpty(),"aftermath fade is finite");
        System.out.printf("W5_GEOMETRY_PASS near=%d normal=%d low=%d protected/no-clip/lease/long-clock=true%n",feet.size(),normal,low);
    }
}
