package me.copimine.client;

public class AssetTest {
    public static void main(String[] args) {
        var geometry=ChameleonGuardianGeometry.load();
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
