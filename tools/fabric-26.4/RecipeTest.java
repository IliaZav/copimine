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
        var materials=Set.of("x","y","z","a","b","c","d","e");
        var outputs=Set.of("chups");
        var defaults=new RecipeBook.Catalog(1,Map.of("chups",new RecipeBook.Recipe(List.of("a","b","c","d","e"),60,3,false,true)));
        Files.writeString(file,new Gson().toJson(defaults));
        for(var parts:List.of(Set.of("x","y","z"),Set.of("a","b","x","y","z")))
            if(!RecipeBook.match(defaults,parts,false).id().equals("zhuzevo"))throw new AssertionError();
        if(!RecipeBook.match(defaults,Set.of("x","y","a","b","c"),false).id().isEmpty()
            || !RecipeBook.match(defaults,Set.of("e","d","b","c","a"),false).id().equals("chups"))throw new AssertionError();
        var formula=Set.of("a","b","c","d","e");
        var soul=new RecipeBook.Catalog(1,Map.of("chups",new RecipeBook.Recipe(List.copyOf(formula),60,3,true,true)));
        for(boolean nether:new boolean[]{false,true}){
            var regular=RecipeBook.match(defaults,formula,nether);
            var special=RecipeBook.match(soul,formula,nether);
            if(!regular.id().equals("chups")||regular.wrongHeat()!=nether
                ||!special.id().equals("chups")||special.wrongHeat()==nether)
                throw new AssertionError("wrong reaction to cauldron mode: "+nether);
        }
        try{RecipeBook.match(defaults,Set.of("a","b"),false);throw new AssertionError();}catch(IllegalArgumentException ok){}
        try(var book=new RecipeBook(file,outputs,materials)){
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
            for(int n:new int[]{0,181,55,66}){
                recipe.addProperty("seconds",n);
                var response=client.send(req.PUT(HttpRequest.BodyPublishers.ofString(doc.toString())).build(),body);
                if(response.statusCode()!=switch(n){case 55->200;case 66->409;default->400;})throw new AssertionError(response);
            }
            if(new RecipeBook(file,outputs,materials).snapshot().recipes().get("chups").seconds()!=55)throw new AssertionError();
            long ceiling=9_007_199_254_740_991L;
            var maxDoc=new Gson().toJsonTree(new RecipeBook.Catalog(ceiling,defaults.recipes())).getAsJsonObject();
            Files.writeString(file,maxDoc.toString());
            try(var maxBook=new RecipeBook(file,outputs,materials)){
                if(maxBook.update(maxDoc.toString()).revision()!=ceiling)throw new AssertionError("no-op at revision limit");
                maxDoc.getAsJsonObject("recipes").getAsJsonObject("chups").addProperty("seconds",61);
                try{maxBook.update(maxDoc.toString());throw new AssertionError("invalid revision committed");}
                catch(java.io.IOException expected){}
                var persisted=new RecipeBook(file,outputs,materials).snapshot();
                if(persisted.revision()!=ceiling||persisted.recipes().get("chups").seconds()!=60)
                    throw new AssertionError("original revision changed");
            }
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
