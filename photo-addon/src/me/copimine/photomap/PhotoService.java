package me.copimine.photomap;

import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.world.level.material.MapColor;

final class PhotoService {
    static final Pattern ASSET=Pattern.compile("[a-f0-9]{32}");
    static final int SIDE=128, BYTES=SIDE*SIDE;
    private static final String PATH="/api/internal/photomaps/v1/";
    record Asset(String id,String title){}
    private final String token;
    private final int port;
    PhotoService(String token,int port) {
        if(token==null || !token.matches("[A-Za-z0-9_-]{32,96}") || port<1024 || port>65535)
            throw new IllegalArgumentException("Invalid local photo map service");
        this.token=token; this.port=port;
    }
    record Work(String id,String title,int cols,int rows){
        int count(){return cols*rows;}
    }
    record Part(Asset asset,byte[] pixels){}
    record Print(Work work,List<Part> parts){}

    private static Asset asset(com.google.gson.JsonObject j){
        String id=j.get("id").getAsString(),title=j.get("title").getAsString();
        if(!ASSET.matcher(id).matches()||title.isBlank()||title.codePointCount(0,title.length())>44||
            title.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT))
            throw new IllegalArgumentException("Invalid caption");
        return new Asset(id,title);
    }
    private static Work work(com.google.gson.JsonObject j){
        var a=asset(j);
        int cols=j.get("cols").getAsInt(), rows=j.get("rows").getAsInt();
        if(cols<1||cols>16||rows<1||rows>16)throw new IllegalArgumentException("Invalid dimensions");
        return new Work(a.id(),a.title(),cols,rows);
    }
    List<Work> list(UUID owner) throws IOException {
        var data=get(owner+"/projects",8192,"application/json");
        try{
            var json=JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
            var items=json.getAsJsonArray("items");
            if(items.size()>12)throw new IllegalArgumentException();
            var out=new ArrayList<Work>();
            for(var item:items)out.add(work(item.getAsJsonObject()));
            return List.copyOf(out);
        }catch(RuntimeException ex){throw new IOException("Invalid catalog",ex);}
    }
    Print project(UUID owner,String code) throws IOException {
        if(!code.matches("[a-f0-9]{8,32}"))throw new IOException("Invalid code");
        var data=get(owner+"/project/"+code,6*1024*1024,"application/json");
        try{
            var j=JsonParser.parseString(new String(data,StandardCharsets.UTF_8)).getAsJsonObject();
            var w=work(j);
            var items=j.getAsJsonArray("parts");
            if(items.size()!=w.count())throw new IllegalArgumentException();
            var out=new ArrayList<Part>();
            var ids=new java.util.HashSet<String>();
            for(var item:items){
                var obj=item.getAsJsonObject();
                var a=asset(obj);
                if(!ids.add(a.id()))throw new IllegalArgumentException("Duplicate fragment");
                var pixels=java.util.Base64.getDecoder().decode(obj.get("pixels").getAsString());
                verify(pixels);
                out.add(new Part(a,pixels));
            }
            if(!w.id().startsWith(code)&&ids.stream().noneMatch(id->id.startsWith(code)))
                throw new IllegalArgumentException("Unexpected project");
            return new Print(w,List.copyOf(out));
        }catch(RuntimeException ex){throw new IOException("Invalid project",ex);}
    }
    static void verify(byte[] raw) throws IOException {
        if(raw.length!=BYTES)throw new IOException("Invalid map resolution");
        for(byte b:raw)if((MapColor.getColorFromPackedId(Byte.toUnsignedInt(b))>>>24)==0)
            throw new IOException("Invalid map palette index");
    }

    private byte[] get(String resource,int cap,String type) throws IOException {
        // This address is fixed, never derived from upload metadata, users, headers or DNS.
        var http=(HttpURLConnection)URI.create("http://127.0.0.1:"+port+PATH+resource).toURL().openConnection(Proxy.NO_PROXY);
        http.setInstanceFollowRedirects(false);
        http.setConnectTimeout(1100);
        http.setReadTimeout(1800);
        http.setRequestProperty("Authorization","Bearer "+token);
        http.setRequestProperty("Accept",type);
        http.setUseCaches(false);
        long end=System.nanoTime()+3_000_000_000L;
        try {
            if(http.getResponseCode()!=200 || !type.equals(http.getHeaderField("Content-Type"))
               || http.getContentLengthLong()>cap)throw new IOException("Photo service did not confirm availability");
            try(var in=http.getInputStream();var out=new ByteArrayOutputStream()) {
                var part=new byte[2048];
                int n;
                while((n=in.read(part,0,Math.min(part.length,cap+1-out.size())))!=-1) {
                    if(out.size()+n>cap || System.nanoTime()-end>0)throw new IOException("Photo response limit");
                    out.write(part,0,n);
                }
                return out.toByteArray();
            }
        } finally { http.disconnect(); }
    }
}
