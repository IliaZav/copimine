package me.copimine.fabric;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/** Loopback only. No player accounts, individual ballots, administrator operations or database access. */
public final class PublicFeed {
    private static final Gson JSON=new Gson();
    private static final Map<String,byte[]> cache=new ConcurrentHashMap<>();
    public static void publish(String key,Object data){
        cache.put("/v1/"+key,JSON.toJson(Map.of("schema",1,"updatedAt",System.currentTimeMillis(),
                "data",data)).getBytes(StandardCharsets.UTF_8));
    }
    public static void init(){
        String token=System.getenv("COPIMINE_FEED_TOKEN");
        if(token==null || token.isBlank() || token.length()<32)return;
        var auth=("Bearer "+token).getBytes(StandardCharsets.UTF_8);
        ServerLifecycleEvents.SERVER_STARTED.register(server->{
            try{
                var http=HttpServer.create(new InetSocketAddress("127.0.0.1",
                        Integer.parseInt(System.getenv().getOrDefault("COPIMINE_FEED_PORT","25841"))),16);
                var pool=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(32),
                        Thread.ofPlatform().daemon().factory());
                http.setExecutor(pool);
                http.createContext("/",x->{
                    try(x){
                        var h=x.getRequestHeaders().getFirst("Authorization");
                        if(h==null || !MessageDigest.isEqual(auth,h.getBytes(StandardCharsets.UTF_8))){
                            x.sendResponseHeaders(401,-1);return;
                        }
                        if(!"GET".equals(x.getRequestMethod())){x.sendResponseHeaders(405,-1);return;}
                        var body=cache.get(x.getRequestURI().getRawPath());
                        if(body==null){x.sendResponseHeaders(404,-1);return;}
                        x.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");
                        x.getResponseHeaders().set("Cache-Control","no-store");
                        x.sendResponseHeaders(200,body.length);x.getResponseBody().write(body);
                    }
                });
                http.start();
                ServerLifecycleEvents.SERVER_STOPPING.register(s->{http.stop(0);pool.shutdownNow();});
            }catch(Exception e){System.err.println("CopiMine feed not available: "+e.getClass().getSimpleName());}
        });
    }
}
