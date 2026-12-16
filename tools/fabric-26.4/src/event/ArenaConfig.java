package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import net.minecraft.core.BlockPos;

/** Frozen arena context. An active attempt never silently adopts a moved arena. */
public record ArenaConfig(String world,double x,double y,double z,int radius,
                          double coreX,double coreY,double coreZ) {
    public ArenaConfig {
        if(world==null || !world.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException("Некорректное измерение арены");
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)
                ||!Double.isFinite(coreX)||!Double.isFinite(coreY)||!Double.isFinite(coreZ))
            throw new IllegalArgumentException("Некорректные координаты арены");
        if(radius<16||radius>256) throw new IllegalArgumentException("Радиус арены 16..256");
    }
    public BlockPos core(){return BlockPos.containing(coreX,coreY,coreZ);}
    public double distanceSqr(double px,double pz){double dx=px-x,dz=pz-z;return dx*dx+dz*dz;}

    public static ArenaConfig load(Path file) throws IOException {
        var p=new Properties();
        try(var in=Files.newInputStream(file)){p.load(in);}
        return new ArenaConfig(p.getProperty("world"),
                d(p,"x"),d(p,"y"),d(p,"z"),Integer.parseInt(p.getProperty("radius")),
                d(p,"coreX"),d(p,"coreY"),d(p,"coreZ"));
    }
    private static double d(Properties p,String key) throws IOException {
        try{return Double.parseDouble(p.getProperty(key));}
        catch(RuntimeException e){throw new IOException("Invalid arena "+key,e);}
    }
    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        var p=new Properties();
        p.setProperty("world",world);
        p.setProperty("x",Double.toString(x));p.setProperty("y",Double.toString(y));
        p.setProperty("z",Double.toString(z));p.setProperty("radius",Integer.toString(radius));
        p.setProperty("coreX",Double.toString(coreX));p.setProperty("coreY",Double.toString(coreY));
        p.setProperty("coreZ",Double.toString(coreZ));
        var tmp=Files.createTempFile(file.getParent(),"arena-",".tmp");
        try {
            try(var out=Files.newOutputStream(tmp)){p.store(out,"CopiMine arena");}
            if(!equals(load(tmp))) throw new IOException("Arena round-trip failed");
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }
}