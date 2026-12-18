package me.copimine.client;

import me.copimine.fabric.Protocol;

/** Shot identity is encoded in the visual label, never guessed from a duplicate target. */
final class SiegeFxIds {
    private record Id(String action,long tower,long shot){}
    private SiegeFxIds(){}
    private static Id id(String label){
        int a=label.indexOf(':');if(a<1)return null;
        int b=label.indexOf(':',a+1);
        try{
            String action=label.substring(0,a);
            long tower=Long.parseLong(label.substring(a+1,b<0?label.length():b));
            if(tower<0)return null;
            if(b<0)return action.equals("cancel")?new Id(action,tower,-1):null;
            long shot=Long.parseLong(label.substring(b+1));
            return shot>=0?new Id(action,tower,shot):null;
        }catch(NumberFormatException ignore){return null;}
    }
    static boolean warning(String label){
        Id i=id(label);return label.equals("siege_warning") || i!=null&&i.action.equals("siege_warning");
    }
    static boolean identified(String label){return id(label)!=null;}
    static long tower(String label){var i=id(label);return i==null?-1:i.tower;}
    static boolean cannon(String label){
        Id i=id(label);return label.equals("cannon") || i!=null&&i.action.equals("cannon");
    }
    static boolean refresh(Protocol.Fx stored,Protocol.Fx newer){
        if(stored.kind()!=Protocol.Fx.RING || !warning(stored.label()) || !warning(newer.label()))return false;
        Id a=id(stored.label()),b=id(newer.label());
        return a!=null && b!=null && a.tower==b.tower && a.shot==b.shot;
    }
    static boolean terminal(Protocol.Fx old,Protocol.Fx stop){
        if(stop.kind()!=Protocol.Fx.BATTERY || stop.ticks()!=0)return false;
        Id ended=id(stop.label()),active=id(old.label());
        if(ended!=null){
            if(active==null || active.tower!=ended.tower || (old.kind()!=Protocol.Fx.BATTERY && !warning(old.label())))return false;
            return ended.action.equals("cancel") || (ended.action.equals("impact") || ended.action.equals("cancel-shot")) && active.shot==ended.shot;
        }
        if(stop.label().equals("cancel"))return old.kind()==Protocol.Fx.BATTERY || warning(old.label());
        // Read old recordings / older server messages only for an unkeyed body.
        return active==null&&old.kind()==Protocol.Fx.BATTERY&&stop.a()==old.a()&&stop.b()==old.b()&&stop.c()==old.c();
    }
}
