package me.copimine.fabric.admin;
import java.util.*;
/** Server-thread only. One pending manual action per signed connection, never saved on disk. */
final class DimensionConfirmations {
    private record Plan(Object session,String action,boolean before,String nonce,long expires){}
    private final Map<UUID,Plan> pending=new HashMap<>();
    String prepare(UUID ident,Object session,String action,boolean before,long tick){
        clearExpired(tick);
        String n=UUID.randomUUID().toString();pending.put(ident,new Plan(session,action,before,n,tick+200));return n;
    }
    boolean take(UUID ident,Object session,String action,boolean before,String nonce,long tick){
        var p=pending.remove(ident);
        return p!=null&&p.session==session&&p.action.equals(action)&&p.before==before&&p.expires>=tick&&p.nonce.equals(nonce);
    }
    void clearExpired(long tick){pending.values().removeIf(p->p.expires<tick);}
}
