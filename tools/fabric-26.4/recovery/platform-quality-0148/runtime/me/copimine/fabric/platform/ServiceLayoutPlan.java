package me.copimine.fabric.platform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** A bounded declaration of one small, north-facing Overworld service bay. */
public record ServiceLayoutPlan(String id,Mode mode,Point bank,Point shop,Point tribune) {
    enum Mode { CHECK, APPLY }
    record Point(int x,int y,int z) {
        Point offset(int dx,int dy,int dz){return new Point(x+dx,y+dy,z+dz);}
        int chunkX(){return Math.floorDiv(x,16);} int chunkZ(){return Math.floorDiv(z,16);}
    }
    private static final Set<String> KEYS=Set.of("schema","id","mode","dimension","bank","shop","tribune");
    public static ServiceLayoutPlan parse(String input){
        if(input.length()>2048)throw new IllegalArgumentException("oversized plan");
        var props=new LinkedHashMap<String,String>();
        for(String row:input.split("\\R")){
            row=row.strip();if(row.isEmpty()||row.startsWith("#"))continue;
            int sep=row.indexOf('=');
            if(sep<1||row.indexOf('=',sep+1)>=0)throw new IllegalArgumentException("invalid plan row");
            String key=row.substring(0,sep).strip(),value=row.substring(sep+1).strip();
            if(!KEYS.contains(key) || props.putIfAbsent(key,value)!=null)throw new IllegalArgumentException("unknown or duplicate plan key");
        }
        if(!props.keySet().equals(KEYS)||!"1".equals(props.get("schema"))||!"minecraft:overworld".equals(props.get("dimension")))
            throw new IllegalArgumentException("expected complete Overworld schema 1");
        String id=props.get("id");
        if(!id.matches("[a-z][a-z0-9-]{2,44}"))throw new IllegalArgumentException("invalid plan id");
        Mode mode=switch(props.get("mode")){case "check"->Mode.CHECK;case "apply"->Mode.APPLY;default->throw new IllegalArgumentException("mode must be check or apply");};
        Point bank=point(props.get("bank")),shop=point(props.get("shop")),tribune=point(props.get("tribune"));
        var plan=new ServiceLayoutPlan(id,mode,bank,shop,tribune);
        if(!shop.equals(bank.offset(1,0,0))||!tribune.equals(bank.offset(2,0,0)))throw new IllegalArgumentException("expected one adjacent bank, shop, tribune row");
        for(var p:plan.footprint())if(p.chunkX()!=bank.chunkX()||p.chunkZ()!=bank.chunkZ())throw new IllegalArgumentException("bay must occupy one existing chunk");
        return plan;
    }
    private static Point point(String text){
        if(!text.matches("-?[0-9]{1,8},-?[0-9]{1,4},-?[0-9]{1,8}"))throw new IllegalArgumentException("invalid point coordinates");
        String[] parts=text.split(",");
        var p=new Point(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]),Integer.parseInt(parts[2]));
        if(Math.abs(p.x())>29_999_800||Math.abs(p.z())>29_999_800||p.y() < -2048||p.y()>2048)throw new IllegalArgumentException("coordinate outside bounds");
        return p;
    }
    List<Point> targets(){return List.of(bank,shop,tribune);}
    List<Point> approach(){
        var result=new ArrayList<Point>(15);
        for(int z=-3;z<=-1;z++)for(int x=-1;x<=3;x++)result.add(bank.offset(x,0,z));
        return List.copyOf(result);
    }
    List<Point> footprint(){var r=new ArrayList<Point>(targetCount()+15);r.addAll(targets());r.addAll(approach());return r;}
    private static int targetCount(){return 3;}
    String marker(){return "copimine-service-layout:1\n"+id+"\n"+bank+"\n"+shop+"\n"+tribune+"\n";}
}
