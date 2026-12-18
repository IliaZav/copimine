package me.copimine.client;

import me.copimine.fabric.event.ChargeChannel.Progress;

public class AssetTest {
    public static void main(String[] args) throws Exception {
        for(boolean cannon:new boolean[]{true,false}){
            var from=new net.minecraft.world.phys.Vec3(-4,11,0);
            var to=new net.minecraft.world.phys.Vec3(18,0,9);
            var shot=new me.copimine.fabric.SiegeBallistics(from,to,cannon);
            if(shot.at(0).distanceTo(from)>1e-6 || shot.at(shot.duration()).distanceTo(to)>1e-6
                    || shot.at(shot.duration()/2).y<=5.5)throw new AssertionError("volley arc");
        }
        System.out.println("Siege salvo origins, midpoints and fixed targets OK");
        try(var jar=new java.util.jar.JarFile(args[0])){
            int decoded=0;
            for(var entry:jar.stream().filter(e->e.getName().endsWith(".png")).toList()){
                try(var in=jar.getInputStream(entry)){
                    if(javax.imageio.ImageIO.read(in)==null)throw new AssertionError(entry.getName());
                    decoded++;
                } catch(java.io.IOException e){throw new AssertionError(entry.getName(),e);}
            }
            if(decoded==0)throw new AssertionError("no packaged textures");
            System.out.println("decoded PNG textures="+decoded);
        }
        var hold=new me.copimine.fabric.event.ChargeChannel();
        var player=java.util.UUID.randomUUID();
        for(int run=0;run<3;run++){
            hold.start(player,"drop");
            for(int t=1;t<300;t++)if(hold.advance(player,"drop")!=Progress.HOLDING)throw new AssertionError("early");
            if(run==0)hold.remove(player);
            if(hold.advance(player,run==1?"swapped":"drop")!=(run==2?Progress.COMPLETE:Progress.CANCELLED)
                    || hold.advance(player,"drop")!=Progress.CANCELLED)
                throw new AssertionError("channel cancellation, completion or replay");
        }
        System.out.println("300 tick channel, release, swap, duplicate OK");
        var geometry=ChameleonGuardianGeometry.load();
        for(int id=1;id<=16;id++)for(int t=0;t<100;t+=4){
            var pose=GuardianMotion.sample(id,t,100,t,0);
            geometry.faces(pose,0,(x,y,z,u,v,nx,ny,nz)->{
                if(!Float.isFinite(x+y+z+nx+ny+nz))throw new AssertionError("invalid combat pose");
            });
        }
        System.out.println("400 combat and defeat Guardian pose frames OK");
        for(String clip:new String[]{"IDLE_BREATH","RUN","MELEE_SWIPE","DYING"}) {
            if(!UserEndBossAnimationPlayer.hasClip(clip))throw new AssertionError(clip);
            var pose=UserEndBossAnimationPlayer.sample(clip,5);
            int[] count={0};
            geometry.faces(pose,0,(x,y,z,u,v,nx,ny,nz)->{
                if(!Float.isFinite(x+y+z+u+v+nx+ny+nz))throw new AssertionError(clip);
                count[0]++;
            });
            if(count[0]==0 || count[0]%4!=0)throw new AssertionError(clip);
            System.out.println(clip+" vertices="+count[0]);
        }
    }
}
