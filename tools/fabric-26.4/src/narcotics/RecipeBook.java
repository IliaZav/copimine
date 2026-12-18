package me.copimine.fabric.narcotics;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.util.*;
import java.util.concurrent.*;
import java.net.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.function.Consumer;

/** Dedicated site backend route. One durable revision for all worlds. */
final class RecipeBook implements AutoCloseable {
    record Recipe(List<String> ingredients,int seconds,int yieldLimit,boolean nether,boolean enabled){}
    record Catalog(long revision, Map<String,Recipe> recipes){}
    static final String PATH="/api/v1/admin/alchemy/recipes";
    private static final long MAX_REVISION=9_007_199_254_740_991L;
    private static final Gson JSON=new Gson();
    private final Path file;
    private final Set<String> outputs,materials;
    private volatile Catalog current;
    private HttpServer server;
    private ExecutorService pool;

    RecipeBook(Path file,Set<String> outputs,Set<String> materials)throws IOException {
        this.file=file;
        this.outputs=Set.copyOf(outputs);
        this.materials=Set.copyOf(materials);
        current=decode(Files.readString(file));
    }
    record Result(String id,int errors,boolean wrongHeat){}
    static Result match(Catalog catalog,Set<String> input,boolean nether){
        require(input.size()>=3 && input.size()<=6);
        int fewest=input.size();
        for(var e:catalog.recipes.entrySet()){
            var r=e.getValue();
            if(!r.enabled)continue;
            int extra=0;
            for(var key:input)if(!r.ingredients.contains(key))extra++;
            if(extra==0 && input.size()==r.ingredients.size())
                return new Result(e.getKey(),0,r.nether!=nether);
            fewest=Math.min(fewest,extra);
        }
        return new Result(fewest>=3?"zhuzevo":"",fewest,false);
    }
    Catalog snapshot(){return current;}
    private static void require(boolean valid){if(!valid)throw new IllegalArgumentException();}
    private static long number(JsonObject o,String key,long min,long max){
        var v=o.getAsJsonPrimitive(key);
        require(v.isNumber()&&v.getAsString().matches("[0-9]{1,16}"));
        long n=Long.parseLong(v.getAsString());require(n>=min && n<=max);return n;
    }
    private static boolean flag(JsonObject o,String key){
        var v=o.getAsJsonPrimitive(key);require(v.isBoolean());return v.getAsBoolean();
    }
    private Catalog decode(String body){
        var root=JsonParser.parseString(body).getAsJsonObject();
        require(root.size()==2);
        long version=number(root,"revision",1,MAX_REVISION);
        var recipes=root.getAsJsonObject("recipes");
        require(recipes.keySet().equals(outputs));
        var map=new TreeMap<String,Recipe>();
        var unique=new HashSet<Set<String>>();
        for(String id:recipes.keySet()){
            var r=recipes.getAsJsonObject(id);
            var keys=new TreeSet<String>();
            var parts=r.getAsJsonArray("ingredients");
            require(r.size()==5 && parts.size()>=3 && parts.size()<=6);
            for(var part:parts){
                require(part.isJsonPrimitive() && part.getAsJsonPrimitive().isString()
                    && materials.contains(part.getAsString()) && keys.add(part.getAsString()));
            }
            require(unique.add(keys));
            map.put(id,new Recipe(List.copyOf(keys),
                (int)number(r,"seconds",20,180),(int)number(r,"yieldLimit",1,3),
                flag(r,"nether"),flag(r,"enabled")));
        }
        return new Catalog(version,Collections.unmodifiableMap(map));
    }
    synchronized Catalog update(String body)throws IOException{
        Catalog input=decode(body);
        if(input.revision!=current.revision)return null;
        if(input.recipes.equals(current.recipes))return current;
        if(input.revision==MAX_REVISION)throw new IOException("Alchemy revision limit reached");
        var next=new Catalog(Math.incrementExact(input.revision),input.recipes);
        Files.createDirectories(file.getParent());
        var tmp=Files.createTempFile(file.getParent(),"alchemy-",".tmp");
        try{
            Files.writeString(tmp,JSON.toJson(next));
            try(var channel=java.nio.channels.FileChannel.open(tmp,StandardOpenOption.WRITE)){channel.force(true);}
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(tmp);}
        current=next;
        return next;
    }
    void start(int port,String token,Consumer<Catalog> notify)throws IOException{
        require(token!=null && token.length()>=32);
        var key=("Bearer "+token).getBytes(StandardCharsets.UTF_8);
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",port),8);
        pool=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(16),
            Thread.ofPlatform().daemon().name("Recipe-API-",0).factory());
        server.setExecutor(pool);
        server.createContext(PATH,x->{
            try(x){
                x.getResponseHeaders().set("Cache-Control","no-store");
                String auth=x.getRequestHeaders().getFirst("Authorization");
                if(auth==null || !MessageDigest.isEqual(key,auth.getBytes(StandardCharsets.UTF_8))){
                    x.sendResponseHeaders(401,-1);return;
                }
                if(!PATH.equals(x.getRequestURI().getRawPath())){x.sendResponseHeaders(404,-1);return;}
                Catalog result;
                switch(x.getRequestMethod()){
                    case "GET" -> result=current;
                    case "PUT" -> {
                        String type=x.getRequestHeaders().getFirst("Content-Type");
                        if(type==null || !type.split(";",2)[0].trim().equalsIgnoreCase("application/json")){
                            x.sendResponseHeaders(415,-1);return;
                        }
                        var bytes=x.getRequestBody().readNBytes(16385);
                        if(bytes.length>16384){x.sendResponseHeaders(413,-1);return;}
                        try{result=update(new String(bytes,StandardCharsets.UTF_8));}
                        catch(RuntimeException bad){x.sendResponseHeaders(400,-1);return;}
                        catch(IOException bad){x.sendResponseHeaders(503,-1);return;}
                        if(result==null){x.sendResponseHeaders(409,-1);return;}
                        notify.accept(result);
                        System.out.println("COPIMINE_ALCHEMY revision="+result.revision);
                    }
                    default -> {x.sendResponseHeaders(405,-1);return;}
                }
                var bytes=JSON.toJson(result).getBytes(StandardCharsets.UTF_8);
                x.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");
                x.sendResponseHeaders(200,bytes.length);x.getResponseBody().write(bytes);
            }
        });
        server.start();
    }
    int port(){return server.getAddress().getPort();}
    public void close(){if(server!=null)server.stop(0);if(pool!=null)pool.shutdownNow();}
}
