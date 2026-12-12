package me.copimine.endevent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.*;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Purely visual props. No inventory, progression or block writes. */
final class RiftTribute {
    record Winner(UUID uuid, String name) {}
    private final Location center;
    private final Consumer<Entity> owner;
    private final List<Entity> spawned = new ArrayList<>();
    private final List<BlockDisplay> effigy = new ArrayList<>();

    RiftTribute(Location center, Consumer<Entity> owner) {
        this.center=center.clone();
        this.owner=owner;
    }

    private <T extends Entity> T keep(T entity) {
        spawned.add(entity);
        entity.setPersistent(false);
        entity.setGravity(false);
        entity.setInvulnerable(true);
        owner.accept(entity);
        return entity;
    }

    void clear() {
        for(Entity e:spawned) if(e.isValid()) e.remove();
        spawned.clear();
        effigy.clear();
    }

    private BlockDisplay stone(Material material,double x,double y,double z,float w,float h,float depth,float yaw) {
        Location at=center.clone().add(x,y,z);
        at.setYaw(yaw);
        at.setPitch(0);
        return keep(at.getWorld().spawn(at, BlockDisplay.class, display -> {
            display.setBlock(material.createBlockData());
            display.setBrightness(new Display.Brightness(material==Material.SEA_LANTERN?15:11,15));
            display.setTransformation(new Transformation(new Vector3f(-w/2,0,-depth/2),
                    new Quaternionf(),new Vector3f(w,h,depth),new Quaternionf()));
            display.setTeleportDuration(3);
            display.setViewRange(1.7F);
        }));
    }

    void monument(List<Winner> people) {
        for(int i=0;i<3;i++) {
            float side=4.6F-i*.65F;
            stone(i==1?Material.CHISELED_STONE_BRICKS:Material.POLISHED_DEEPSLATE,
                    0,-.08+i*.18,0,side,.18F,side,0);
        }
        // Open centre around the original core. The inscription faces both approaches.
        for(int s:new int[]{-1,1}) {
            double x=s*1.72;
            stone(Material.DEEPSLATE_TILES,x,.25,-.9,.87F,3.8F,.87F,0);
            stone(Material.CALCITE,x,3.92,-.9,1.05F,.3F,1.05F,0);
            stone(Material.SEA_LANTERN,x,4.22,-.9,.49F,.54F,.49F,45);
            stone(Material.AMETHYST_BLOCK,x,4.76,-.9,.7F,.62F,.7F,45);
            stone(Material.CRYING_OBSIDIAN,x,.63,-.44,.21F,3.08F,.09F,0);
        }
        stone(Material.CHISELED_DEEPSLATE,0,3.55,-.9,3.35F,.63F,.6F,0);
        stone(Material.GILDED_BLACKSTONE,0,4.18,-.9,2.1F,.3F,.6F,0);
        stone(Material.BEACON,0,4.48,-.9,.88F,.88F,.88F,45);
        for(int i=0;i<people.size();i++) {
            int row=i/9, n=Math.min(9,people.size()-row*9);
            double a=(i%9-(n-1)*.5)*.299, r=5.1+row*1.65;
            double x=r*Math.sin(a),z=-r*Math.cos(a);
            float yaw=(float)Math.toDegrees(a);
            Location feet=center.clone().add(x,.43+row*.36,z);
            if(!feet.getWorld().isChunkLoaded(feet.getBlockX()>>4,feet.getBlockZ()>>4)) continue;
            feet.setYaw(yaw);
            feet.setPitch(0);
            stone(Material.CHISELED_STONE_BRICKS,x,-.07,z,1.34F,.4F+row*.36F,1.34F,yaw);
            stone(Material.AMETHYST_BLOCK,x,.33+row*.36,z,1.15F,.1F,1.15F,yaw);
            statue(feet,people.get(i));
        }
    }

    // The historical compile gate predates Paper's Mannequin. Resolve it only on 26.3.
    private void statue(Location feet,Winner winner) {
        LivingEntity figure=null;
        try {
            Class<? extends LivingEntity> type=Class.forName("org.bukkit.entity.Mannequin").asSubclass(LivingEntity.class);
            Class<?> profileType=Class.forName("io.papermc.paper.datacomponent.item.ResolvableProfile");
            Player online=Bukkit.getPlayer(winner.uuid());
            var profile=online==null ? Bukkit.createProfile(winner.uuid(),winner.name()) : online.getPlayerProfile();
            if (online == null) profile.completeFromCache();
            Object skin=profileType.getMethod("resolvableProfile",com.destroystokyo.paper.profile.PlayerProfile.class)
                    .invoke(null,profile);
            figure=keep(feet.getWorld().spawn(feet,type));
            figure.setCollidable(false);
            figure.setSilent(true);
            figure.setRemoveWhenFarAway(false);
            type.getMethod("setImmovable",boolean.class).invoke(figure,true);
            type.getMethod("setProfile",profileType).invoke(figure,skin);
            type.getMethod("setDescription",net.kyori.adventure.text.Component.class).invoke(figure,new Object[]{null});
            figure.setCustomName("§b◈ §f"+winner.name());
            figure.setCustomNameVisible(true);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            if(figure!=null) figure.remove();
            Bukkit.getLogger().warning("RIFT_STATUE_FALLBACK "+unavailable);
            TextDisplay label=keep(feet.getWorld().spawn(feet.clone().add(0,1.45,0),TextDisplay.class));
            label.setText("§b◈ §f"+winner.name());
            label.setBillboard(Display.Billboard.CENTER);
        }
    }

    void silhouette() {
        for(int side:new int[]{-1,1}) {
            effigy.add(stone(Material.DEEPSLATE_TILES,side*.68,0,0,.98F,2.4F,1,0));
            effigy.add(stone(Material.GILDED_BLACKSTONE,side*1.9,2.7,0,1.2F,1.6F,1.15F,0));
            effigy.add(stone(Material.OBSIDIAN,side*2.15,1.6,.25,.83F,1.23F,1,0));
            effigy.add(stone(Material.AMETHYST_BLOCK,side*1.34,4.1,0,.47F,1.7F,.58F,45));
        }
        effigy.add(stone(Material.BLACKSTONE,0,2.25,0,2.9F,2.2F,1.55F,0));
        effigy.add(stone(Material.CRYING_OBSIDIAN,0,4.4,0,1.74F,1.5F,1.52F,0));
        effigy.add(stone(Material.SEA_LANTERN,0,5.1,.79,1.44F,.19F,.12F,0));
        effigy.add(stone(Material.SEA_LANTERN,0,3.22,.84,.63F,.67F,.63F,45));
    }

    void kneel(int tick) {
        if(tick>200) return;
        for(int i=0;i<effigy.size();i++) {
            var display=effigy.get(i);
            if(tick==200) { display.remove(); continue; }
            double settle=Math.clamp((tick-60)/80D,0,1), burst=Math.clamp((tick-140-i)/44D,0,1);
            double a=i*2.4;
            double x=Math.sin(a)*burst*4.5;
            double y=-(i==0 || i==4 ? .35 : 1.15)*settle+burst*2.5;
            double z=Math.cos(a)*burst*4.5+settle*.65;
            var t=display.getTransformation();
            var size=new Vector3f(t.getScale());
            // Use the display origin, never integrate the previous translation.
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(2);
            display.setTransformation(new Transformation(new Vector3f((float)x-size.x/2,(float)y,(float)z-size.z/2),
                    new Quaternionf().rotateX((float)(.22*settle+burst*3)).rotateY((float)(a*burst)),
                    size,new Quaternionf()));
        }
    }

    static void corona(Location center,int age) {
        if(age%4!=0 || age<0 || age>280) return;
        double t=Math.min(1,age/140D);
        double radius=age<140 ? 8.5-6*t : age<200 ? 2.5+(age-140)*.21 : 15.1*(280-age)/80D;
        for(int i=0;i<36;i++) {
            double a=i*Math.PI/18+age*.042;
            double y=.28+Math.sin(Math.PI*age/280)*(.7+3.1*Math.pow(Math.sin(3*a-age*.08),2));
            Location point=center.clone().add(Math.cos(a)*radius,y,Math.sin(a)*radius);
            center.getWorld().spawnParticle(i%3==0?Particle.END_ROD:Particle.REVERSE_PORTAL,
                    point,1,.04,.04,.04,.01);
        }
        if(age==140) center.getWorld().playSound(center,"copimineclient:score/vault",1.3F,.81F);
        if(age==200) center.getWorld().playSound(center,Sound.BLOCK_BEACON_ACTIVATE,1.25F,.7F);
    }
}
