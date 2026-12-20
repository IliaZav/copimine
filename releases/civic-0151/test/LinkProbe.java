package com.copimine.fixture;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

public final class LinkProbe implements PreLaunchEntrypoint {
    @Override public void onPreLaunch(){
        for(String name:new String[]{
            "net.minecraft.client.renderer.GameRenderer","me.copimine.client.AdminScreen",
            "me.copimine.fabric.ServiceScreen","me.copimine.fabric.LabScreen",
            "me.copimine.client.TripVisuals","me.copimine.client.SealCeilingRift"}){
            try { Class.forName(name,false,getClass().getClassLoader()).getDeclaredMethods(); }
            catch(ReflectiveOperationException e){throw new AssertionError(name,e);}
            System.out.println("LINKED "+name);
        }
        System.out.println("LINK_PROBE_OK");
        System.exit(0);
    }
}
