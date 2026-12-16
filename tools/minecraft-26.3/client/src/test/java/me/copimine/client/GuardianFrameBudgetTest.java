package me.copimine.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.ArrayList;
import java.util.List;

class GuardianFrameBudgetTest {
    @Test void skippedSkyPassDoesNotAccumulate() {
        var queue = new ArrayList<Integer>();
        for(int frame=0; frame<8192; frame++) {
            assertEquals(frame==0 ? 0 : 6,SkyFrameQueue.discardPrevious(queue));
            for(int i=0;i<6;i++) queue.add(frame);
        }
        assertEquals(6,queue.size());
        assertTrue(queue.stream().allMatch(layer -> layer == 8191));
    }

    @Test void strikesArePlantedEvenWhenBlendingOutOfBeam() {
        var crouch = UserEndBossAnimationPlayer.braceBeam(
                UserEndBossAnimationPlayer.sample("CHEST_STRIKE",22),1);
        assertTrue(crouch.hasBoneDelta("group6") || crouch.hasBoneDelta("right_leg_low"));
        for (String id : List.of("GROUND_SLAM","MELEE_SWIPE","CHEST_STRIKE","FINAL_STRIKE","CAST_IMPACT")) {
            for(int tick=0;tick<120;tick+=4){
                var blended=UserEndBossAnimationPlayer.blend(crouch,UserEndBossAnimationPlayer.sample(id,tick),.15F);
                var stance=UserEndBossAnimationPlayer.combatStance(blended,id,tick,0);
                assertFalse(stance.hasBoneDelta("group6"));
                assertTrue(Math.abs(stance.deltaFor("right_leg_low").rotation().x()) <= 6);
                assertTrue(Math.abs(stance.deltaFor("left_leg").rotation().x()) <= 6);
            }
        }
    }

    @Test void streamedGeometryMatchesAllReferenceVertices() {
        var mesh=ChameleonGuardianGeometry.load();
        for(String id:List.of("RUN","MELEE_SWIPE","GROUND_SLAM","FINAL_STRIKE","COCOON_LAND")){
            var pose=UserEndBossAnimationPlayer.sample(id,14);
            for(int tier=0;tier<=2;tier++){
                var reference=mesh.faces(pose,tier);
                int[] index={0};
                mesh.faces(pose,tier,(x,y,z,u,v,nx,ny,nz)->{
                    int i=index[0]++;
                    var face=reference.get(i/4);
                    var point=face.vertices().get(i%4);
                    assertEquals(point.x(),x,.0001F); assertEquals(point.y(),y,.0001F);
                    assertEquals(point.z(),z,.0001F); assertEquals(point.u(),u); assertEquals(point.v(),v);
                    assertEquals(face.normal().x(),nx,.0001F); assertEquals(face.normal().y(),ny,.0001F);
                    assertEquals(face.normal().z(),nz,.0001F);
                });
                assertEquals(reference.size()*4,index[0]);
            }
        }
    }
}
