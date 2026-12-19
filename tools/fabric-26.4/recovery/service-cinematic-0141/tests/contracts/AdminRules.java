package me.copimine.client;
import java.util.ArrayList;
public final class AdminRules {
    public static void main(String[] args) throws Exception {
        var requires = AdminScreen.class.getDeclaredMethod("requiresConfirmation",String.class);
        requires.setAccessible(true);
        var misses = new ArrayList<String>();
        for (String action : new String[]{"cmeco admin credit DemoMiner 25 confirm","cmeco admin debit DemoMiner 25 confirm",
                "cmadmin scene DemoMiner 0","cmeco admin freeze DemoMiner","cmeco admin unfreeze DemoMiner","gamemode creative DemoMiner",
                "weather rain","time set day","tp @s DemoMiner","save-all","cmrift wave 4","cmrift boss 3","cmrift start","cmrift stop",
                "cmrift resume","cmrift cleanup","cmworld safecheck"}) {
            if (!(boolean)requires.invoke(null,action)) misses.add("unguarded:" + action);
        }
        for(String action : new String[]{"cmadmin scene DemoMiner 1","cmadmin scene DemoMiner 10","cmadmin performance","cmrift status",
                "whitelist list","difficulty","cmeco admin reconcile","cmworld gui","cmeco balance DemoMiner"}) {
            if ((boolean)requires.invoke(null,action)) misses.add("overguarded:" + action);
        }
        if(!misses.isEmpty()) throw new AssertionError("ADMIN_CONFIRMATION_RULES " + misses);
        System.out.println("ADMIN_CONFIRMATION_RULES_PASS initialGuardPreserved=true arConfirm=true sceneStopConfirm=true readImmediate=true");
    }
}
