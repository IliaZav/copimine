package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;

/** Durable attempt identity. A restart never invents a fresh official run. */
public final class RunState {
    public long generation;
    public String phase="UNCONFIGURED";
    public int wave;
    public int progress;
    public int target;
    public double bossHealth;
    public int bossPhase;
    public boolean defeated;
    public final Map<String,Long> cooldowns=new HashMap<>();
    public int ramPlate=7;
    public boolean ramDefeated;
    public long handoffAtMillis;
    public int deliveries;
    public int cycles;
    public final int[] obeliskHealth={-1,-1,-1,-1,-1,-1};
    public boolean bossRepelDone;
    public boolean bossDestruction20;
    public boolean bossDestruction10;
    public String lastSealState="";
    /** Finite native shield actors. Warnings/lash contacts are not replayed. */
    record LiveRoot(double x,double y,double z,float hp,int variant,long delay) {
        LiveRoot {
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(hp)
                ||hp<=0||hp>64||variant<0||variant>=3||delay<0||delay>6000)
                throw new IllegalArgumentException("Invalid Last Seal root receipt");
        }
        String encode(){return x+","+y+","+z+","+hp+","+variant+","+delay;}
        static LiveRoot decode(String entry){
            var v=entry.split(",",-1);
            if(v.length!=6)throw new IllegalArgumentException("Invalid Last Seal root receipt");
            return new LiveRoot(Double.parseDouble(v[0]),Double.parseDouble(v[1]),Double.parseDouble(v[2]),
                    Float.parseFloat(v[3]),Integer.parseInt(v[4]),Long.parseLong(v[5]));
        }
    }
    final List<LiveRoot> liveRoots=new ArrayList<>();
    public final LinkedHashSet<UUID> roster=new LinkedHashSet<>();
    /** Generation-bound legal deaths; value is the original return deadline. */
    final Map<UUID,Long> partyDown=new LinkedHashMap<>();
    boolean partyWiped(){
        return official && !defeated && !roster.isEmpty() && partyDown.keySet().containsAll(roster);
    }
    public final Set<String> deliveredCharges=new LinkedHashSet<>();
    public final LinkedHashSet<String> paid=new LinkedHashSet<>();
    public boolean official;

    public static RunState fresh(long generation,Collection<UUID> players){
        var state=new RunState();
        state.generation=generation;state.official=true;
        state.roster.addAll(players);
        return state;
    }
    public boolean active(){
        return !phase.equals("UNCONFIGURED") && !phase.equals("UNLOCKED") && !phase.equals("CLEAN");
    }
    /** Preserve proven victory when converting an interrupted attempt to recovery. */
    void checkpointInterruptedVictory(){
        if("BOSS_FINISH".equals(phase) || "VICTORY_PROCESSING".equals(phase))
            defeated=true;
    }
    boolean shouldResumeVictory(){return wave>=8 && defeated;}
    /** A reserved Wave 7 handoff cannot perform the one-time inventory repair again. */
    public int handoffTicks(long now){
        long remaining=Math.clamp(handoffAtMillis-now,0L,40_000L);
        return (int)Math.max(1,(remaining+49L)/50L);
    }
    boolean waveObjectiveComplete(){
        return switch(wave){
            case 1->deliveries>=3;
            case 2,3->progress>=3;
            case 4->target>=3 && target<=6 && progress>=target;
            case 5->target>=5 && target<=10 && progress>=target;
            case 6->ramDefeated;
            case 7->progress>=4;
            default->false;
        };
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        var p=new Properties();
        p.setProperty("generation",Long.toString(generation));
        p.setProperty("phase",phase);
        p.setProperty("wave",Integer.toString(wave));
        p.setProperty("progress",Integer.toString(progress));
        p.setProperty("target",Integer.toString(target));
        p.setProperty("bossHealth",Double.toString(bossHealth));
        p.setProperty("defeated",Boolean.toString(defeated));
        cooldowns.forEach((key,value)->p.setProperty("seal."+key,value.toString()));
        p.setProperty("bossPhase",Integer.toString(bossPhase));
        p.setProperty("ramPlate",Integer.toString(ramPlate));
        p.setProperty("ramDefeated",Boolean.toString(ramDefeated));
        p.setProperty("handoffAtMillis",Long.toString(handoffAtMillis));
        p.setProperty("deliveries",Integer.toString(deliveries));
        p.setProperty("cycles",Integer.toString(cycles));
        for(int i=0;i<obeliskHealth.length;i++)if(obeliskHealth[i]>=0)
            p.setProperty("obelisk."+i,Integer.toString(obeliskHealth[i]));
        p.setProperty("bossRepelDone",Boolean.toString(bossRepelDone));
        p.setProperty("bossDestruction20",Boolean.toString(bossDestruction20));
        p.setProperty("bossDestruction10",Boolean.toString(bossDestruction10));
        p.setProperty("lastSealState",lastSealState);
        for(int i=0;i<liveRoots.size();i++)p.setProperty("nativeRoot."+i,liveRoots.get(i).encode());
        p.setProperty("official",Boolean.toString(official));
        p.setProperty("roster",roster.stream().map(UUID::toString).reduce("",(a,b)->a.isEmpty()?b:a+","+b));
        partyDown.forEach((id,deadline)->p.setProperty("partyDown."+id,deadline.toString()));
        p.setProperty("paid",String.join(",",paid));
        p.setProperty("deliveredCharges",String.join(",",deliveredCharges));
        var tmp=Files.createTempFile(file.getParent(),"run-",".tmp");
        try {
            try(var out=Files.newOutputStream(tmp)){p.store(out,"CopiMine End Rift attempt");}
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }
    public static RunState load(Path file) throws IOException {
        if(Files.notExists(file)) return null;
        var p=new Properties();
        try(var in=Files.newInputStream(file)){p.load(in);}
        var s=new RunState();
        try {
            s.generation=Long.parseLong(p.getProperty("generation","0"));
            s.phase=p.getProperty("phase","UNCONFIGURED");
            s.wave=Integer.parseInt(p.getProperty("wave","0"));
            s.progress=Integer.parseInt(p.getProperty("progress","0"));
            s.target=Integer.parseInt(p.getProperty("target","0"));
            s.bossHealth=Double.parseDouble(p.getProperty("bossHealth","0"));
            s.defeated=Boolean.parseBoolean(p.getProperty("defeated","false"));
            for(var k:p.stringPropertyNames())if(k.startsWith("seal."))
                s.cooldowns.put(k.substring(5),Math.clamp(Long.parseLong(p.getProperty(k)),0L,3000L));
            s.bossPhase=Integer.parseInt(p.getProperty("bossPhase","0"));
            s.ramPlate=Integer.parseInt(p.getProperty("ramPlate","7"));
            s.ramDefeated=Boolean.parseBoolean(p.getProperty("ramDefeated","false"));
            s.handoffAtMillis=Math.max(0,Long.parseLong(p.getProperty("handoffAtMillis","0")));
            // 0.12.3 already applied heal and repair before publishing this phase.
            if(s.handoffAtMillis==0 && s.wave==7 && s.progress>=4 && s.phase.equals("PRE_BOSS_COOLDOWN"))
                s.handoffAtMillis=1;
            s.deliveries=Integer.parseInt(p.getProperty("deliveries","0"));
            s.cycles=Integer.parseInt(p.getProperty("cycles","0"));
            for(int i=0;i<s.obeliskHealth.length;i++)
                s.obeliskHealth[i]=Math.clamp(Integer.parseInt(p.getProperty("obelisk."+i,"-1")),-1,3);
            // Read the transitional receipt as well as native Astra checkpoints.
            s.defeated|=Boolean.parseBoolean(p.getProperty("bossDefeated","false"));
            s.checkpointInterruptedVictory();
            s.bossRepelDone=Boolean.parseBoolean(p.getProperty("bossRepelDone","false"));
            s.bossDestruction20=Boolean.parseBoolean(p.getProperty("bossDestruction20","false"));
            s.bossDestruction10=Boolean.parseBoolean(p.getProperty("bossDestruction10","false"));
            s.lastSealState=p.getProperty("lastSealState","");
            for(int i=0;i<4;i++){
                String root=p.getProperty("nativeRoot."+i);
                if(root!=null)s.liveRoots.add(LiveRoot.decode(root));
            }
            s.official=Boolean.parseBoolean(p.getProperty("official","false"));
            for(String id:p.getProperty("roster","").split(",")) if(!id.isBlank()) s.roster.add(UUID.fromString(id));
            for(String key:p.stringPropertyNames())if(key.startsWith("partyDown.")){
                var id=UUID.fromString(key.substring("partyDown.".length()));
                long deadline=Long.parseLong(p.getProperty(key));
                if(!s.roster.contains(id) || deadline<=0)throw new IllegalArgumentException("Invalid party death receipt");
                s.partyDown.put(id,deadline);
            }
            for(String id:p.getProperty("paid","").split(",")) if(!id.isBlank()) s.paid.add(id);
            for(String id:p.getProperty("deliveredCharges","").split(","))
                if(!id.isBlank())s.deliveredCharges.add(UUID.fromString(id).toString());
        } catch(RuntimeException e){throw new IOException("Invalid attempt state",e);}
        return s;
    }
    public void delete(Path file) throws IOException {Files.deleteIfExists(file);}
}