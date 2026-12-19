package me.copimine.fabric.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.world.WorldModule;
import me.copimine.fabric.world.WorldSettings;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;

/** Authorized local administration; simulate a write failure inside a new temporary config dir. */
public final class AdminWorldStatusFixture implements DedicatedServerModInitializer {
    private static final Path FILE=Path.of("config/copimine/worlds.properties");
    private record Result(boolean executed,int value){}
    private boolean done;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.adminWorldResult"))throw new IllegalStateException("loopback only");
        ServerTickEvents.END_SERVER_TICK.register(this::test);
    }
    private static void must(boolean condition,String failure){if(!condition)throw new AssertionError(failure);}
    private static List<Result> invoke(MinecraftServer server,String cmd){
        var replies=new ArrayList<Result>();
        var context=server.createCommandSourceStack().withCallback((ok,result)->replies.add(new Result(ok,result)));
        server.getCommands().performPrefixedCommand(context,cmd);
        return List.copyOf(replies);
    }
    private void test(MinecraftServer server){
        if(done||server.getTickCount()<25)return;
        done=true;
        var saved=FILE.resolveSibling("qa-world-settings.backup");
        try{
            must(Files.isRegularFile(FILE)&&!Files.exists(saved)&&!WorldModule.netherOpen(),"invalid disposable starting state");
            Files.move(FILE,saved,StandardCopyOption.ATOMIC_MOVE);
            Files.createDirectory(FILE);
            List<Result> failure;
            try {
                failure=invoke(server,"cmadmin world nether open");
                must(!WorldModule.netherOpen()&&Files.isDirectory(FILE),"failed world operation falsely changed runtime settings");
            }finally{
                Files.delete(FILE);
                Files.move(saved,FILE,StandardCopyOption.ATOMIC_MOVE);
            }
            must(failure.size()==1&&failure.getFirst().value()==0,"ADMIN_WORLD_FALSE_SUCCESS callbacks="+failure);
            var success=invoke(server,"cmadmin world nether open");
            must(success.size()==1&&success.getFirst().value()==1&&WorldModule.netherOpen()&&WorldSettings.load(FILE).nether(),
                "genuine world open was not reported and persisted "+success);
            var apply=invoke(server,"cmadmin world border apply");
            must(apply.size()==1&&apply.getFirst().value()==1,"border apply did not return real completion "+apply);
            System.out.println("ADMIN_WORLD_RESULT_PASS exactFailureSingle=true persistedOpenSingle=true borderApplySingle=true");
        }catch(Throwable failure){
            failure.printStackTrace();
            System.err.println("ADMIN_WORLD_RESULT_FAIL "+failure);
        }finally{
            server.halt(false);
        }
    }
}
