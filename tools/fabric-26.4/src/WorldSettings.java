package me.copimine.fabric.world;

import java.io.*;
import java.nio.file.*;
import java.util.Properties;

public record WorldSettings(boolean nether, boolean end, int radius) {
    public WorldSettings {
        if(radius<1000 || radius>100000) throw new IllegalArgumentException("Invalid world radius");
    }
    static boolean flag(Properties p,String key) throws IOException {
        return switch(p.getProperty(key,"")) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IOException("Invalid "+key);
        };
    }
    public static WorldSettings load(Path path) throws IOException {
        Properties p=new Properties();
        try(var in=Files.newInputStream(path)){p.load(in);}
        return new WorldSettings(flag(p,"nether"),flag(p,"end"),Integer.parseInt(p.getProperty("radius")));
    }
    public void save(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        var temp=Files.createTempFile(path.getParent(),"worlds-",".tmp");
        try {
            var p=new Properties();
            p.setProperty("nether",Boolean.toString(nether));
            p.setProperty("end",Boolean.toString(end));
            p.setProperty("radius",Integer.toString(radius));
            try(var out=Files.newOutputStream(temp)){p.store(out,"CopiMine WorldCore");}
            if(!equals(load(temp)))throw new IOException("WorldCore verification failed");
            Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(temp);}
    }
}
