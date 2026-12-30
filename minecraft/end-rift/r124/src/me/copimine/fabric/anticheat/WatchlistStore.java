package me.copimine.fabric.anticheat;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** R116: server-side suspicion evidence only. No enforcement decision or user/client scanning. */
public final class WatchlistStore implements AutoCloseable {
    private static final Gson GSON=new GsonBuilder().create();
    private static final int CAP=1000, FLAGS=64, SAMPLES=120;
    private static final long TEN_MIN=600_000L;
    private static final long RETAIN=30L*24*60*60*1000;
    private static final Pattern CODE=Pattern.compile("(?:MOVE|COMBAT|BADPACKET|WORLD|INV|PLAYER|ATTEST)_[A-Z0-9_]{1,48}");
    private static final Pattern VL=Pattern.compile("(reach|aura|fly|speed|nofall|world|abilFly|badpkt|phase|vel|aim|fastuse)=([0-9]{1,6})");
    private static final Pattern EVIDENCE=Pattern.compile("(?<![A-Za-z])(moveRate|ping|farPlace|max|farBreak|nukerSameTick|hardness|invalidSlot|ticks|targets|hits20t|interval|dist|dot|dy|blinkJump|airTicks|air|pred|prevDy|fallen|h|vehSpeed|elytraSpeed|snapDeg|returnDeg|maceFall|actualDrop|kbRatio|expKb|obsKb|phaseDist|invSpeed|releases20t|risk|vl)=([-+]?[0-9]{1,6}(?:\\.[0-9]{1,4})?)");
    private static final Pattern NAME=Pattern.compile("[A-Za-z0-9_]{1,16}");
    private final Map<String, Subject> subjects=new LinkedHashMap<>();
    private final Path file;
    private final ScheduledExecutorService writer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"copimine-watchlist-store");t.setDaemon(true);return t;});
    private boolean dirty, unavailable, saveFailed;
    private static final class Subject {
        String uuid, name, lastCode; long openedAt,lastFlag,clearedAt,revision; boolean active;
        int flagCount; List<Flag> flags=new ArrayList<>(); List<Sample> samples=new ArrayList<>();
    }
    private record Flag(long at, String check, Map<String,Integer> vl, Map<String,Double> evidence){}
    private record Sample(long at, int speedTenths, int verticalTenths, int airTicks,int pingMs,int attacks20t,boolean grounded,String mode){}
    public WatchlistStore(Path file) {
        this.file=file;
        if(Files.exists(file)) try {
            if(Files.size(file)>32_000_000L) throw new IOException("oversize watchlist");
            Subject[] rows=GSON.fromJson(Files.readString(file,StandardCharsets.UTF_8),Subject[].class);
            if(rows==null || rows.length>CAP)throw new IOException("invalid watchlist");
            for(Subject x:rows){
                if(!UUID.fromString(x.uuid).toString().equals(x.uuid)||!NAME.matcher(x.name).matches()||x.flags==null||x.samples==null||x.flags.size()>FLAGS||x.samples.size()>SAMPLES||x.revision<1)throw new IOException("invalid watchlist subject");
                subjects.put(x.uuid,x);
            }
        }catch(Exception e){ unavailable=true;subjects.clear();System.err.println("COPIMINE_WATCHLIST_LOAD_FAILED; existing evidence retained");}
        writer.scheduleWithFixedDelay(this::flush,1,1,TimeUnit.SECONDS);
    }
    public synchronized boolean available(){return !unavailable;}
    public synchronized boolean active(UUID id){Subject x=subjects.get(id.toString());return !unavailable&&x!=null&&x.active;}
    public synchronized int activeCount(){if(unavailable)return 0;int n=0;for(Subject x:subjects.values())if(x.active)n++;return n;}
    public synchronized boolean flag(UUID id,String name,String code,String vl,String detail,long now){
        if(unavailable||id==null||name==null||!NAME.matcher(name).matches()||code==null||!CODE.matcher(code).matches())return false;
        String key=id.toString(); Subject x=subjects.get(key);
        if(x==null){
            if(subjects.size()>=CAP){
                var oldest=subjects.values().stream().filter(a->!a.active).min(Comparator.comparingLong(a->a.lastFlag));
                if(oldest.isEmpty())return false;subjects.remove(oldest.get().uuid);
            }
            x=new Subject();x.uuid=key;x.name=name;subjects.put(key,x);
        }
        boolean opened=!x.active;x.name=name;x.active=true;if(opened)x.openedAt=now;
        x.revision++;x.lastFlag=now;x.lastCode=code;x.flagCount=Math.min(Integer.MAX_VALUE-1,x.flagCount+1);
        Map<String,Integer> metrics=new TreeMap<>();Matcher m=VL.matcher(vl==null?"":vl);while(m.find())metrics.put(m.group(1),Integer.parseInt(m.group(2)));
        Map<String,Double> evidence=new TreeMap<>();Matcher em=EVIDENCE.matcher(detail==null?"":detail);while(em.find())evidence.put(em.group(1),Double.parseDouble(em.group(2)));
        x.flags.add(new Flag(now,code,Map.copyOf(metrics),Map.copyOf(evidence)));while(x.flags.size()>FLAGS)x.flags.removeFirst(); dirty=true;
        return opened;
    }
    public synchronized void sample(UUID id,long now,double speed,double vertical,int air,int ping,int attacks,boolean grounded,String mode){
        if(!active(id))return;Subject x=subjects.get(id.toString());
        if(!x.samples.isEmpty()&&now-x.samples.getLast().at()<4500)return;
        String safe=mode!=null&&Set.of("survival","creative","adventure","spectator").contains(mode)?mode:"unknown";
        x.samples.removeIf(y->now-y.at()>TEN_MIN);
        x.samples.add(new Sample(now,quantize(speed),quantize(vertical),bound(air,0,10000),bound(ping,0,10000),bound(attacks,0,1000),grounded,safe));
        while(x.samples.size()>SAMPLES)x.samples.removeFirst();dirty=true;
    }
    private static int quantize(double n){return Double.isFinite(n)?bound((int)Math.round(Math.max(-1000,Math.min(n,1000))*10),-10000,10000):0;}
    private static int bound(int n,int min,int max){return Math.max(min,Math.min(max,n));}
    public synchronized boolean clear(UUID id,long revision,long now){
        Subject x=subjects.get(id.toString());if(unavailable||x==null||!x.active||x.revision!=revision)return false;
        x.active=false;x.clearedAt=now;x.revision++;dirty=true;return true;
    }
    private void prune(long now){
        if(subjects.values().removeIf(x->!x.active && now-Math.max(x.lastFlag,x.clearedAt)>RETAIN))dirty=true;
        for(Subject x:subjects.values())if(x.samples.removeIf(y->now-y.at()>TEN_MIN))dirty=true;
    }
    public synchronized JsonObject dossier(UUID id,long now){
        prune(now);JsonObject r=new JsonObject();r.addProperty("ok",!unavailable);r.addProperty("available",!unavailable);r.addProperty("durable",!saveFailed);
        Subject x=subjects.get(id.toString());r.add("watch",x==null?JsonNull.INSTANCE:GSON.toJsonTree(x));return r;
    }
    public synchronized JsonObject list(long now){
        prune(now);JsonObject r=new JsonObject();r.addProperty("ok",!unavailable);r.addProperty("available",!unavailable);r.addProperty("durable",!saveFailed);
        JsonArray rows=new JsonArray();subjects.values().stream().filter(x->x.active).sorted(Comparator.comparingLong((Subject x)->x.lastFlag).reversed()).forEach(x->{
            JsonObject o=new JsonObject();o.addProperty("uuid",x.uuid);o.addProperty("name",x.name);o.addProperty("openedAt",x.openedAt);o.addProperty("lastFlag",x.lastFlag);o.addProperty("lastCode",x.lastCode);o.addProperty("flagCount",x.flagCount);rows.add(o);
        });r.add("players",rows);return r;
    }
    private void flush(){
        String payload;
        synchronized(this){if(unavailable)return;prune(System.currentTimeMillis());if(!dirty)return;payload=GSON.toJson(subjects.values());dirty=false;}
        try{
            Files.createDirectories(file.getParent());Path temp=file.resolveSibling(file.getFileName()+".pending");
            Files.writeString(temp,payload,StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);
            try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
           synchronized(this){saveFailed=false;}
        }catch(IOException e){synchronized(this){dirty=true;saveFailed=true;}System.err.println("COPIMINE_WATCHLIST_SAVE_FAILED");}
    }
    @Override public void close(){writer.shutdown();try{writer.awaitTermination(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}if(writer.isTerminated())flush();}
}

