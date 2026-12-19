package me.copimine.fabric.election;
import java.util.*;
public final class LedgerTest {
    private static void must(boolean v,String text){if(!v)throw new AssertionError(text);}
    public static void main(String[] args){
        var l=new ElectionLedger();
        l.read(null);
        UUID a=UUID.randomUUID(),b=UUID.randomUUID(),c=UUID.randomUUID(),actor=UUID.randomUUID(),op=UUID.randomUUID(),voter=UUID.randomUUID();
        var names=Map.of(a,"Quartz",b,"Oak",c,"Copper");
        l.count(1,1,names,List.of(a,b,b,c),101);
        must(l.pending().outcome().equals("RUNOFF"),"no strict majority must result in runoff");
        must(l.recentRounds().isEmpty(),"unconfirmed tally leaked");
        l.seal(1,1,"RUNOFF",105);l.clearDecision();
        l.count(1,2,Map.of(a,"Quartz",b,"Oak",c,"Copper"),List.of(b,b,c,a,b),110);
        must(l.pending().winner().equals(b),"runoff winner");
        var request=new ElectionLedger.Request(op,actor.toString(),"website",0,"confirm",null,"Confirmed lawful local fixture");
        var receipt=l.commitAdmin(request,1,"PRESIDENT",123);
        l.seal(1,2,"CONFIRMED",125);l.clearDecision();
        var item=l.draft(1,"Town hall","Build a publicly accessible board.",130);
        must(item!=null&&l.draft(1,"Other draft","Only one outstanding draft.",131)==null,"draft concurrency");
        must(!l.moderate(2,item,true)&&l.view(1,"PUBLISHED").isEmpty(),"expired term crossed");
        must(l.moderate(1,item,true)&&l.view(1,"PUBLISHED").size()==1,"actionable mandate");
        l.step();l.commitGame(actor.toString(),"term_expired","","Scheduled",150);
        String content=l.snapshot();
        must(!content.contains(voter.toString()),"no private voter identity");
        var restored=new ElectionLedger();restored.read(content);
        must(restored.prior(op).request().equals(request)&&restored.prior(op).reply().equals(receipt),"durable operator receipt");
        must(restored.recentRounds().size()==2&&restored.view(1,"PUBLISHED").size()==1&&restored.auditBefore(0).size()==2,"durable append history");
        must(restored.auditBefore(receipt.revision()).isEmpty(),"exclusive pagination");
        must(!ElectionLedger.reason("x\ninvalid")&&ElectionLedger.reason("Court finding"),"reason validation");
        System.out.println("CIVIC_LEDGER_PASS strict_majority=true private_tentative=true persistent_receipt=true term_isolation=true");
    }
}
