package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.Protocol;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/** Batches the elite meshes into the existing translucent-emissive WHITE pass. */
final class RiftEliteMesh {
    private RiftEliteMesh(){}
    static boolean draw(PoseStack.Pose pose,VertexConsumer out,Protocol.Fx fx,double age,Vec3 camera){
        String label=fx.label();
        if(!EliteGeometry.supported(label))return false;
        if(fx.ticks()<=0)return true;
        var origin=new EliteGeometry.P(fx.x()-camera.x,fx.y()-camera.y,fx.z()-camera.z);
        if(!origin.finite())return true;
        var payload=switch(label){
            case "elite_fangs_warn","elite_fangs_hit","elite_spears_warn","elite_spear_launch" ->
                new EliteGeometry.P(fx.a()-fx.x(),fx.b()-fx.y(),fx.c()-fx.z());
            default->new EliteGeometry.P(fx.a(),fx.b(),fx.c());
        };
        EliteGeometry.emit(label,payload,age/fx.ticks(),fx.color(),facets(pose,out,origin));
        return true;
    }
    private static EliteGeometry.Facets facets(PoseStack.Pose pose,VertexConsumer out,EliteGeometry.P origin){
        return (a,b,c,d,rgba)->{
            var normal=b.sub(a).cross(c.sub(a)).unit();
            vertex(pose,out,origin.add(a),normal,0,0,rgba);
            vertex(pose,out,origin.add(b),normal,1,0,rgba);
            vertex(pose,out,origin.add(c),normal,1,1,rgba);
            vertex(pose,out,origin.add(d),normal,0,1,rgba);
        };
    }
    private static void vertex(PoseStack.Pose pose,VertexConsumer out,EliteGeometry.P p,EliteGeometry.P n,float u,float v,int color){
        out.addVertex(pose,(float)p.x(),(float)p.y(),(float)p.z()).setColor(color).setUv(u,v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
            .setNormal(pose,(float)n.x(),(float)n.y(),(float)n.z());
    }
}
