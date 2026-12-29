package me.copimine.fabric.admin;
import java.util.UUID;
public final class DimensionConfirm107{
    static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
       var d=new DimensionConfirmations();var id=UUID.randomUUID();var connection=new Object();
       var n=d.prepare(id,connection,"end_toggle",false,100);ok(d.take(id,connection,"end_toggle",false,n,101));ok(!d.take(id,connection,"end_toggle",false,n,102));
       n=d.prepare(id,connection,"end_toggle",false,120);ok(!d.take(id,connection,"end_toggle",true,n,130));
       n=d.prepare(id,connection,"end_toggle",false,121);ok(!d.take(id,new Object(),"end_toggle",false,n,130));
       n=d.prepare(id,connection,"end_toggle",false,121);ok(!d.take(id,connection,"nether_toggle",false,n,130));
       n=d.prepare(id,connection,"end_toggle",false,121);ok(!d.take(id,connection,"end_toggle",false,n,400));
       n=d.prepare(id,connection,"nether_toggle",false,401);ok(!d.take(UUID.randomUUID(),connection,"nether_toggle",false,n,402));ok(d.take(id,connection,"nether_toggle",false,n,403));
       System.out.println("DIMENSION_CONFIRMATION_PASS valid,replay,state,connection,action,expiry,identity");
    }
}
