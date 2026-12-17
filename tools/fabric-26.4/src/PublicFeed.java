package me.copimine.fabric;

import com.google.gson.*;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/**
 * Loopback-only read API for the website and Discord bots.
 *
 * <p>The API never executes commands and never queries PostgreSQL directly.
 * Modules publish immutable snapshots through {@link #publish(String,Object)}.
 * A public token grants read access; a separate private token is required for
 * owner-only routes. Individual ballots and account credentials are never
 * published.</p>
 */
public final class PublicFeed {
    private static final Gson JSON=new Gson();
    private static final Map<String,byte[]> cache=new ConcurrentHashMap<>();
    private static final Map<String,Long> lastSeen=new ConcurrentHashMap<>();
    private static final long MIN_INTERVAL_MS=1_000L;
    private static volatile String publicToken="";
    private static volatile String privateToken="";

    private PublicFeed(){}

    public static void publish(String key,Object data){
        String path=key.startsWith("/")?key:"/api/v1/"+key;
        var envelope=new LinkedHashMap<String,Object>();
        envelope.put("schema",1);
        envelope.put("updatedAt",System.currentTimeMillis());
        envelope.put("data",data);
        cache.put(path,JSON.toJson(envelope).getBytes(StandardCharsets.UTF_8));
    }

    /** Optional signed webhook. Without a configured URL this is a strict no-op. */
    public static void publishEvent(String type,Object data){
        String endpoint=System.getenv("COPIMINE_WEBHOOK_URL");
        String secret=System.getenv("COPIMINE_WEBHOOK_SECRET");
        if(endpoint==null||endpoint.isBlank()||secret==null||secret.length()<16)return;
        var payload=JSON.toJson(Map.of("schema",1,"type",type,"sentAt",System.currentTimeMillis(),"data",data));
        CompletableFuture.runAsync(()->{
            try{
                var client=java.net.http.HttpClient.newBuilder()
                        .connectTimeout(java.time.Duration.ofSeconds(3)).build();
                var signature=hmac(secret,payload);
                var request=java.net.http.HttpRequest.newBuilder(URI.create(endpoint))
                        .timeout(java.time.Duration.ofSeconds(5))
                        .header("Content-Type","application/json")
                        .header("X-CopiMine-Event",type)
                        .header("X-CopiMine-Signature","sha256="+signature)
                        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(payload))
                        .build();
                client.send(request,java.net.http.HttpResponse.BodyHandlers.discarding());
            }catch(Exception ignored){}
        });
    }

    public static void init(){
        publicToken=env("COPIMINE_FEED_TOKEN");
        privateToken=env("COPIMINE_PRIVATE_TOKEN");
        if(publicToken.length()<32)return;
        ServerLifecycleEvents.SERVER_STARTED.register(server->{
            try{
                int port=Integer.parseInt(System.getenv().getOrDefault("COPIMINE_FEED_PORT","25841"));
                var http=HttpServer.create(new InetSocketAddress("127.0.0.1",port),32);
                var pool=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(64),
                        Thread.ofPlatform().daemon().name("CopiMine-API-",0).factory());
                http.setExecutor(pool);
                http.createContext("/",x->handle(x));
                http.start();
                ServerLifecycleEvents.SERVER_STOPPING.register(s->{http.stop(0);pool.shutdownNow();});
            }catch(Exception e){System.err.println("CopiMine API not available: "+e.getClass().getSimpleName());}
        });
    }

    private static void handle(HttpExchange exchange){
        try{
            String path=exchange.getRequestURI().getPath();
            String method=exchange.getRequestMethod();
            String remote=exchange.getRemoteAddress()==null?"?":exchange.getRemoteAddress().getAddress().getHostAddress();
            if(!rateOk(remote)){error(exchange,429,"RATE_LIMITED","Too many requests");return;}
            if(!"GET".equals(method)){error(exchange,405,"METHOD_NOT_ALLOWED","GET only");return;}
            if(path.equals("/api/v1/health")){
                json(exchange,200,Map.of("schema",1,"status","ok","time",System.currentTimeMillis()));return;
            }
            boolean privateRoute=path.startsWith("/api/v1/private/");
            String expected=privateRoute?privateToken:publicToken;
            if(expected.isBlank()||!authorized(exchange,expected)){
                error(exchange,401,"UNAUTHORIZED","Bearer token required");return;
            }
            if(privateRoute){
                error(exchange,404,"PROFILE_NOT_LINKED","Private profile is available only after account linking");return;
            }
            String key=normalize(path);
            byte[] body=cache.get(key);
            if(body==null){error(exchange,404,"NOT_FOUND","No published snapshot for "+key);return;}
            exchange.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");
            exchange.getResponseHeaders().set("Cache-Control","no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options","nosniff");
            exchange.sendResponseHeaders(200,body.length);
            try(var out=exchange.getResponseBody()){out.write(body);}
        }catch(Exception e){
            try{error(exchange,500,"INTERNAL","The snapshot is temporarily unavailable");}catch(Exception ignored){}
        }finally{exchange.close();}
    }

    /** Map aliases to the module snapshots. Public data only. */
    private static String normalize(String path){
        return switch(path){
            case "/api/v1/server/status","/api/v1/server/statistics"->"/api/v1/server/status";
            case "/api/v1/economy/statistics"->"/api/v1/bank";
            case "/api/v1/economy/leaderboard"->"/api/v1/economy/leaderboard";
            case "/api/v1/elections/current","/api/v1/elections/candidates",
                 "/api/v1/elections/results","/api/v1/president/current"->"/api/v1/election";
            case "/api/v1/events/current","/api/v1/events/end-rift"->"/api/v1/event";
            case "/api/v1/events/end-rift/leaderboard"->"/api/v1/event/leaderboard";
            case "/api/v1/worlds/status"->"/api/v1/worlds";
            default->{
                if(path.startsWith("/api/v1/players/")&&path.endsWith("/profile"))
                    yield "/api/v1/players/"+path.substring("/api/v1/players/".length(),path.length()-"/profile".length());
                yield path;
            }
        };
    }

    private static boolean authorized(HttpExchange exchange,String expected){
        String header=exchange.getRequestHeaders().getFirst("Authorization");
        if(header==null||!header.startsWith("Bearer "))return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                header.substring(7).getBytes(StandardCharsets.UTF_8));
    }

    private static boolean rateOk(String key){
        long now=System.currentTimeMillis();
        Long previous=lastSeen.get(key);
        if(previous!=null&&now-previous<MIN_INTERVAL_MS)return false;
        lastSeen.put(key,now);
        if(lastSeen.size()>2048)lastSeen.entrySet().removeIf(e->now-e.getValue()>60_000L);
        return true;
    }

    private static String env(String name){
        String value=System.getenv(name);
        return value==null?"":value;
    }

    private static String hmac(String secret,String body)throws Exception{
        var mac=javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    private static void json(HttpExchange exchange,int status,Object value)throws IOException{
        byte[] body=JSON.toJson(value).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control","no-store");
        exchange.sendResponseHeaders(status,body.length);
        try(var out=exchange.getResponseBody()){out.write(body);}
    }

    private static void error(HttpExchange exchange,int status,String code,String message)throws IOException{
        json(exchange,status,Map.of("error",Map.of("code",code,"message",message,"status",status)));
    }
}