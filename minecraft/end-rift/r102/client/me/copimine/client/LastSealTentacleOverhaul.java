package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/** Compatibility entry points from R88. Render the six authored cubes, their UVs and the
 * 12 source clips on the actual tracked rail; no overlay, new collision or synthetic skin.
 * The dormant implementation of the same mesh path can be verified in the R84/85 release. */
public final class LastSealTentacleOverhaul {
    private LastSealTentacleOverhaul() {}

    static void artistQuads(ArtistTentacleRig.Rig rig, boolean detailed, ArtistTentacleRig.Sink sink) {
        if (rig != null && rig.bones().size() >= 2 && sink != null) ArtistTentacleRig.emit(rig, detailed, sink);
    }

    public static void drawRig(ArtistTentacleRig.Rig rig, boolean detailed, Vec3 offset, int light,
                               PoseStack poses, SubmitNodeCollector out) {
        if (rig == null || rig.bones().size() < 2) return;
        final Vec3 eye = offset == null ? Vec3.ZERO : offset;
        // ATLAS is the byte-identical 64x64 kagune_texture.png, not a white effect texture.
        out.submitCustomGeometry(poses, RenderTypes.entityCutout(LastSealLimbRender.ATLAS), (pose, consumer) ->
            artistQuads(rig, detailed, (a,b,c,d) -> {
                Vec3 edge=b.p().subtract(a.p());
                Vec3 normal=edge.cross(c.p().subtract(a.p())).normalize();
                if (normal.lengthSqr()<.5) normal=edge.cross(d.p().subtract(a.p())).normalize();
                if (normal.lengthSqr()<.5) return;
                vertex(pose,consumer,a,eye,normal,light); vertex(pose,consumer,b,eye,normal,light);
                vertex(pose,consumer,c,eye,normal,light); vertex(pose,consumer,d,eye,normal,light);
            }));
    }
    private static void vertex(PoseStack.Pose pose,VertexConsumer consumer,ArtistTentacleRig.Corner k,
                               Vec3 eye, Vec3 n,int light) {
        var p=k.p().subtract(eye);
        consumer.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(-1)
            .setUv(k.u(),k.v()).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
    }
    /** Older quad adapters have only two UV corners. The active renderer above keeps
     * independent authored UVs for all four vertices on every clipped face. */
    public static void emitLimb(LastSealLimbMesh.Input input, LastSealLimbMesh.Sink sink) {
        if(input == null || sink == null) return;
        var rig = ArtistTentacleRig.ordinary(input,0,input.age(),input.age());
        artistQuads(rig,input.distanceSq()<32400,(a,b,c,d)->sink.quad(a.p(),b.p(),c.p(),d.p(),a.u(),a.v(),c.u(),c.v(),-1));
    }
}
