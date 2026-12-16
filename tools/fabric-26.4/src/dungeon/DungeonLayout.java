package me.copimine.fabric.dungeon;

import java.util.*;
import java.nio.file.*;
import java.io.*;
import me.copimine.dungeon.domain.Cuboid;

/** Immutable layout. A door owns only the mod's blocks placed in a clear opening. */
public final class DungeonLayout {
    public enum Kind { ROOM, CORRIDOR, ENTRANCE, EXIT, SPAWN, TRIGGER, SECRET, WAVE, MUSIC, CHECKPOINT, CAMERA, REGION, GATE, ENTRY }
    public record Area(String name,String dimension,Kind kind,Cuboid box,boolean enabled) {
        public Area {
            if(!name.matches("[a-z0-9_-]{1,40}") || !dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
                throw new IllegalArgumentException("Некорректное имя или измерение");
            if(box.minX() < -30000000 || box.maxX()>30000000 || box.minZ() < -30000000 ||
                    box.maxZ()>30000000 || box.minY() < -2048 || box.maxY()>2047)
                throw new IllegalArgumentException("За пределами мира");
            int max=kind==Kind.GATE?32:kind==Kind.CAMERA?4:kind==Kind.TRIGGER||kind==Kind.SPAWN||kind==Kind.MUSIC?64:512;
            if(box.sizeX()>max || box.sizeY()>max || box.sizeZ()>max)
                throw new IllegalArgumentException("Слишком большая область");
            if(kind==Kind.GATE && (box.sizeX()!=1 && box.sizeZ()!=1))
                throw new IllegalArgumentException("Проём должен быть толщиной в один блок");
        }
        public String key(){return kind+"."+name;}
        public boolean contains(String dim,int x,int y,int z){return dimension.equals(dim)&&box.contains(x,y,z);}
        public Area toggle(boolean state){return new Area(name,dimension,kind,box,state);}
    }
    private final Map<String,Area> areas;
    public Collection<Area> all(){return areas.values();}
    public DungeonLayout(){areas=Map.of();}
    private DungeonLayout(Map<String,Area> source){areas=Map.copyOf(source);}
    public Area find(Kind k,String name){return areas.get(k+"."+name);}
    public DungeonLayout put(Area area) {
        var copy=new HashMap<>(areas);
        var old=copy.put(area.key(),area);
        if(copy.size()>256) throw new IllegalArgumentException("Лимит областей");
        if(old!=null && (!old.dimension.equals(area.dimension)||!old.box.equals(area.box)))
            throw new IllegalArgumentException("Имя уже занято. Сначала удалите старую область");
        if(area.kind==Kind.GATE) for(var other:areas.values()) {
            if(other.kind==Kind.GATE && !area.name.equals(other.name) &&
                    area.dimension.equals(other.dimension) && area.box.intersects(other.box))
                throw new IllegalArgumentException("Ворота пересекаются: "+other.name);
        }
        return new DungeonLayout(copy);
    }
    public DungeonLayout remove(Area area) {
        if(area.kind==Kind.GATE && area.enabled)throw new IllegalArgumentException("Сначала откройте ворота");
        var copy=new HashMap<>(areas);
        copy.remove(area.key());
        return new DungeonLayout(copy);
    }
    public boolean protectedAt(String dim,int x,int y,int z) {
        for(var a:areas.values()) if(a.enabled && a.kind!=Kind.ENTRY && a.contains(dim,x,y,z))return true;
        return false;
    }
    public static DungeonLayout load(Path file)throws IOException {
        var result=new DungeonLayout();
        if(Files.notExists(file))return result;
        for(var line:Files.readAllLines(file)){
            var p=line.split(" ",-1);
            if(p.length!=10 || !(p[3].equals("true")||p[3].equals("false")))throw new IOException("Invalid area row");
            int[] n=Arrays.stream(p,4,10).mapToInt(Integer::parseInt).toArray();
            var a=new Area(p[0],p[1],Kind.valueOf(p[2]),new Cuboid(n[0],n[1],n[2],n[3],n[4],n[5]),Boolean.parseBoolean(p[3]));
            if(result.areas.containsKey(a.key()))throw new IOException("Duplicate "+a.key());
            result=result.put(a);
        }
        return result;
    }
    public void save(Path file)throws IOException {
        var lines=new ArrayList<String>();
        for(var a:new TreeMap<>(areas).values()){
            var b=a.box;
            lines.add(String.join(" ",a.name,a.dimension,a.kind.name(),String.valueOf(a.enabled))+" "+
                    b.minX()+" "+b.minY()+" "+b.minZ()+" "+b.maxX()+" "+b.maxY()+" "+b.maxZ());
        }
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"dungeon-",".tmp");
        try {
            Files.write(tmp,lines);
            if(!areas.equals(load(tmp).areas))throw new IOException("Layout round-trip failed");
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }
}
