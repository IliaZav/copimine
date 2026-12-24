package me.copimine.fabric.dungeon;
import com.google.gson.Gson;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.StandardOpenOption.*;

final class DungeonPlanStore {
    static final Gson JSON=new Gson();
    record Wave(String area,String spawn,String mob,int count,double hp,double damage,double speed) {
        Wave(String area,String spawn,String mob,int count){this(area,spawn,mob,count,0,0,0);}
        Wave { name(area);name(spawn);if(!DungeonMobRules.valid(mob)||count<1||count>(DungeonMobRules.boss(mob)?1:24)
            ||!Double.isFinite(hp)||hp<0||hp>500||!Double.isFinite(damage)||damage<0||damage>25||!Double.isFinite(speed)||speed<0||speed>.5)
          bad("Шаблон/число/HP/урон/скорость вне допустимых границ"); }
    }
    record Reward(String key,int x,int y,int z){Reward{if(key==null||!key.matches("[a-z0-9._-]{1,48}:[a-z0-9._/-]{1,96}")||key.contains(".."))bad("Укажите namespaced ID таблицы добычи");}}
    record Plan(String id,String room,String trigger,String entrance,String exit,String exitGate,int liveCap,List<Wave> waves,Reward reward){
        Plan{
            name(id);name(room);name(trigger);name(entrance);name(exit);
            if(!"-".equals(exitGate)){name(exitGate);if(entrance.equals(exitGate))bad("Вход и выход требуют разных ворот");}
            if(liveCap<1||liveCap>8)bad("Лимит одновременно живых: 1–8");
            waves=List.copyOf(waves);
            if(waves.size()>8||waves.stream().mapToInt(Wave::count).sum()>72||waves.stream().map(Wave::area).distinct().count()!=waves.size())
                bad("Допустимо 8 отдельных зон волн, 72 врага всего");
        }
        Plan append(Wave value){var n=new ArrayList<>(waves);n.add(value);return new Plan(id,room,trigger,entrance,exit,exitGate,liveCap,n,reward);}
        Plan replace(int at,Wave value){if(at<0||at>=waves.size())bad("Нет такой волны"); var n=new ArrayList<>(waves);n.set(at,value);return new Plan(id,room,trigger,entrance,exit,exitGate,liveCap,n,reward);}
        Plan rebind(String r,String t,String in,String out,String gate,int cap){return new Plan(id,r,t,in,out,gate,cap,waves,reward);}
        Plan remove(int at){if(at<0||at>=waves.size())bad("Нет такой волны");var n=new ArrayList<>(waves);n.remove(at);return new Plan(id,room,trigger,entrance,exit,exitGate,liveCap,n,reward);}
        Plan move(int at,int step){if(Math.abs(step)!=1||at<0||at>=waves.size()||at+step<0||at+step>=waves.size())bad("Нельзя переместить волну");var n=new ArrayList<>(waves);Collections.swap(n,at,at+step);return new Plan(id,room,trigger,entrance,exit,exitGate,liveCap,n,reward);}
        Plan reset(){return new Plan(id,room,trigger,entrance,exit,exitGate,liveCap,List.of(),reward);}
        Plan reward(Reward r){return new Plan(id,room,trigger,entrance,exit,exitGate,liveCap,waves,r);}
        boolean uses(DungeonLayout.Kind k,String n){return switch(k){
            case ROOM->room.equals(n);case TRIGGER->trigger.equals(n);
            case GATE->entrance.equals(n)||exitGate.equals(n);case EXIT->exit.equals(n);
            case WAVE->waves.stream().anyMatch(w->w.area.equals(n));
            case SPAWN->waves.stream().anyMatch(w->w.spawn.equals(n));default->false;
        };}
    }
    record Published(Plan plan,String shapeSha) {
        Published{Objects.requireNonNull(plan);if(shapeSha==null||!shapeSha.matches("[a-f0-9]{64}"))bad("Invalid published geometry");}
    }
    record Definitions(List<Plan> drafts,List<Published> published){
        Definitions{drafts=List.copyOf(drafts);published=List.copyOf(published);if(drafts.size()>24||published.size()>12)bad("Лимит планов");}
    }
    record Debt(UUID attempt,String room,String dimension,List<Long> cells,DungeonProgression.RewardRequest reward,boolean gateFlushed){
        Debt{Objects.requireNonNull(attempt);name(room);if(dimension==null||!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))bad("Некорректный мир");
            cells=List.copyOf(cells);if(cells.size()>64||cells.stream().distinct().count()!=cells.size())bad("Некорректный журнал ворот");
            if(reward!=null&&(!reward.clear().attemptId().equals(attempt)||!reward.clear().roomId().equals(room)||!reward.clear().dimension().equals(dimension)))bad("Некорректная награда");
        }
        Debt withCells(List<Long> p){return new Debt(attempt,room,dimension,p,reward,gateFlushed);}
        Debt flushed(){return new Debt(attempt,room,dimension,cells,reward,true);}
        Debt withReward(DungeonProgression.RewardRequest r){return new Debt(attempt,room,dimension,cells,r,gateFlushed);}
    }
    static void name(String s){if(s==null||!s.matches("[a-z0-9_-]{1,40}"))bad("Имя: 1–40 символов a-z, 0-9, _ или -");}
    static void bad(String s){throw new IllegalArgumentException(s);}
    static <T>T load(Path p,Class<T> cls,T empty)throws IOException{
        if(Files.notExists(p))return empty;
        if(Files.size(p)>384_000)throw new IOException("Oversized dungeon data");
        try{return Objects.requireNonNull(JSON.fromJson(Files.readString(p),cls));}
        catch(RuntimeException e){throw new IOException("Invalid dungeon data",e);}
    }
    static void write(Path dst,Object object)throws IOException{
        Files.createDirectories(dst.getParent());
        var p=Files.createTempFile(dst.getParent(),"dungeon-",".tmp");
        try{
            byte[] data=(JSON.toJson(object)+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            try(var f=FileChannel.open(p,WRITE,TRUNCATE_EXISTING)){
                var b=ByteBuffer.wrap(data);while(b.hasRemaining())f.write(b);f.force(true);
            }
            Files.move(p,dst,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            // Existing data file is fully fsynced. Directory fsync is available on Linux;
            // Windows does not permit directory FileChannels.
            try(var d=FileChannel.open(dst.getParent(),READ)){d.force(true);}
            catch(IOException|UnsupportedOperationException ignored){}
        } finally {Files.deleteIfExists(p);}
    }
}
