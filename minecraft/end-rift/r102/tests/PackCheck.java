package me.copimine.fabric.auth;

import static net.minecraft.network.protocol.common.ServerboundResourcePackPacket.Action.*;

public final class PackCheck {
    public static void main(String[] args) {
        var test=new PackDelivery.Attempt();
        test.apply(FAILED_DOWNLOAD,0);
        if(test.due!=-1||!test.closed)throw new AssertionError("unsolicited");
        for(int i=0;i<3;i++){
            test=new PackDelivery.Attempt();
            test.retries=i;
            test.apply(ACCEPTED,1);
            test.apply(FAILED_DOWNLOAD,2);
            if(i==2){
                if(!test.closed||test.due!=-1)throw new AssertionError("limit");
            }else if(test.closed||test.due!=(i==0?42:122))throw new AssertionError("backoff");
            test.apply(DECLINED,8);
            if(!test.closed)throw new AssertionError("decline");
        }
        test=new PackDelivery.Attempt();
        test.apply(ACCEPTED,1);test.apply(DOWNLOADED,2);
        if(test.closed||test.due!=-1||!test.apply(SUCCESSFULLY_LOADED,3)||!test.closed)throw new AssertionError("reload");
        for(var action:new net.minecraft.network.protocol.common.ServerboundResourcePackPacket.Action[]{
            SUCCESSFULLY_LOADED,DISCARDED,FAILED_RELOAD,INVALID_URL,DECLINED}){
            test=new PackDelivery.Attempt();
            test.apply(ACCEPTED,1);test.apply(action,2);test.apply(FAILED_DOWNLOAD,3);
            if(!test.closed||test.due!=-1)throw new AssertionError(action);
        }
        System.out.println("PACK_STATE PASS acceptedOnly=true declineRespected=true backoffTicks=40,120");
    }
}
