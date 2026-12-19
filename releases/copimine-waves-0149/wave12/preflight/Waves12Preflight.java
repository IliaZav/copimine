package com.copimine.fixture.earlywave;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

public final class Waves12Preflight implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() {
        var env = FabricLoader.getInstance().getEnvironmentType();
        String[] classes = env == EnvType.SERVER
                ? new String[] {"me.copimine.fabric.event.RiftService", "me.copimine.fabric.event.WaveTwoSpectres"}
                : new String[] {"me.copimine.client.RiftSpellGeometry", "me.copimine.client.WaveTwoSceneRenderer",
                    "me.copimine.client.WaveTwoRuptureRenderer", "me.copimine.client.WaveTwoRuptureMesh"};
        for (String name : classes) {
            try { Class.forName(name, false, getClass().getClassLoader()).getDeclaredMethods(); }
            catch (ClassNotFoundException e) { throw new AssertionError(name,e); }
            System.out.println("WAVE12_MIXIN_TARGET " + env + " " + name);
        }
        System.out.println("WAVE12_FABRIC_LINK_PASS " + env + " " + classes.length);
        System.exit(0);
    }
}
