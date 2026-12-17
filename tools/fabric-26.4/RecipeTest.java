package me.copimine.fabric.narcotics;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;

public final class RecipeTest {
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory("recipe-test-");
        var file=dir.resolve("alchemy.json");
        var defaults=Map.of("chups",new RecipeBook.Recipe("sugar",2,1,60,3,false,true));
        try(var book=new RecipeBook(file,defaults)){
            var token=UUID.randomUUID().toString();
            book.start(0,token,c->{});
            var uri=URI.create("http://127.0.0.1:"+book.port()+RecipeBook.PATH);
            var client=HttpClient.newHttpClient();
            var req=HttpRequest.newBuilder(uri);
            var body=HttpResponse.BodyHandlers.ofString();
            if(client.send(req.GET().build(),body).statusCode()!=401)throw new AssertionError();
            req.header("Authorization","Bearer "+token).header("Content-Type","application/json");
            var result=client.send(req.GET().build(),body);
            var doc=JsonParser.parseString(result.body()).getAsJsonObject();
            var recipe=doc.getAsJsonObject("recipes").getAsJsonObject("chups");
            for(int n:new int[]{0,17,5,6}){
                recipe.addProperty("cost",n);
                var response=client.send(req.PUT(HttpRequest.BodyPublishers.ofString(doc.toString())).build(),body);
                if(response.statusCode()!=switch(n){case 5->200;case 6->409;default->400;})throw new AssertionError(response);
            }
            if(new RecipeBook(file,defaults).snapshot().recipes().get("chups").cost()!=5)throw new AssertionError();
        }finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        for(int i=0;i<997;i++){
            var s=AlchemySession.begin(i);
            while(!s.finished()&&!s.failed()){
                int d=Math.floorMod(s.target()-s.dial(),7);
                var a=d>=3||d==0?AlchemySession.Action.PULSE:AlchemySession.Action.RUNE;
                if(s.energy()>88)a=AlchemySession.Action.VENT;
                s=s.act(a);
            }
            if(!s.finished())throw new AssertionError("unreachable "+i);
        }
        System.out.println("Recipe HTTP auth, validation, conflict, durability and 997 puzzles OK");
    }
}
