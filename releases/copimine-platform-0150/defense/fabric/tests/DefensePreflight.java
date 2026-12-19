package me.copimine.defense.fixture;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
public final class DefensePreflight implements PreLaunchEntrypoint {
    @Override public void onPreLaunch(){
        try{
            var loader=getClass().getClassLoader();
            Class.forName("net.minecraft.server.network.ServerGamePacketListenerImpl",false,loader).getDeclaredMethods();
            Class.forName("me.copimine.defense.MovementAuditModule",false,loader).getDeclaredMethods();
        }catch(ReflectiveOperationException e){throw new AssertionError(e);}
        System.out.println("COPIMINE_MOVEMENT_AUDIT_FABRIC_LINK_PASS");
        System.exit(0);
    }
}
