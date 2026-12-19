package me.copimine.fabric.test;

import java.nio.file.Files;
import java.nio.file.Path;
import me.copimine.fabric.event.BlockJournal;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;

/** Stops ONLY a disposable loopback JVM to emulate an interruption before vanilla autosave. */
public final class ArenaJournalCrashFixture implements DedicatedServerModInitializer {
    private static final BlockPos MARK = new BlockPos(5, -55, 5);
    private static final BlockPos OWNER_EDIT = new BlockPos(6, -55, 5);
    private static final BlockPos OUTSIDE = new BlockPos(18, -55, 5);
    private boolean ran;
    private static void must(boolean ok, String why) { if (!ok) throw new AssertionError(why); }

    @Override public void onInitializeServer() {
        must(Boolean.getBoolean("copimine.test.arenaJournalCrash"), "Explicit test opt-in required");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private void tick(MinecraftServer server) {
        if (ran || server.getTickCount()<12) return;
        ran=true;
        try {
            var level=server.overworld();
            Path token=Path.of("arena-journal-disposable-fixture.marker");
            must(Files.isRegularFile(token) && Files.readString(token).equals("disposable-0139-loopback\n"),
                    "Not an opted-in disposable fixture directory");
            var journalPath=RiftService.get().dir().resolve("arena.journal");
            level.getChunk(MARK);
            level.getChunk(OUTSIDE);
            String mode=System.getProperty("copimine.test.arenaJournalMode");
            if ("record".equals(mode)) {
                must(level.getBlockState(MARK).isAir() && level.getBlockState(OWNER_EDIT).isAir()
                        && level.getBlockState(OUTSIDE).isAir(), "Fixture did not get fresh air cells");
                var journal=new BlockJournal(journalPath);
                must(journal.place(level,MARK,Blocks.TINTED_GLASS.defaultBlockState()),"could not journal original air");
                must(journal.place(level,OWNER_EDIT,Blocks.TINTED_GLASS.defaultBlockState()),"could not journal editable cell");
                journal.save();
                must(level.setBlockAndUpdate(OWNER_EDIT,Blocks.GOLD_BLOCK.defaultBlockState()),"could not simulate real build");
                must(level.setBlockAndUpdate(OUTSIDE,Blocks.DIAMOND_BLOCK.defaultBlockState()),"could not place outside sentinel");
                level.save(null,true,false); // Ensure the old battlefield really reached disk.
                must(Files.isRegularFile(journalPath) && level.getBlockState(MARK).is(Blocks.TINTED_GLASS),
                        "fixture lacks persisted temporary arena block");
                journal.restore(level);
                must(Files.notExists(journalPath) && level.getBlockState(MARK).isAir()
                        && level.getBlockState(OWNER_EDIT).is(Blocks.GOLD_BLOCK) && level.getBlockState(OUTSIDE).is(Blocks.DIAMOND_BLOCK),
                        "cleanup did not finish in memory or touched a real build");
                System.out.println("ARENA_JOURNAL_CRASH_WINDOW memoryRestored=true journalRemoved=true physicalTermination=true");
                System.out.flush();
                Runtime.getRuntime().halt(23);
            } else if ("read".equals(mode)) {
                must(Files.notExists(journalPath),"cleanup journal not removed from filesystem");
                must(level.getBlockState(OWNER_EDIT).is(Blocks.GOLD_BLOCK) && level.getBlockState(OUTSIDE).is(Blocks.DIAMOND_BLOCK),
                        "Cold boot lost a non-event block");
                must(level.getBlockState(MARK).isAir(),"Cold boot resurrected temporary arena block after journal deletion");
                System.out.println("ARENA_JOURNAL_CRASH_PASS coldBoot=true arenaRestored=true realBlocksKept=true");
                server.halt(false);
            } else throw new AssertionError("Invalid fixture mode");
        } catch(Throwable failure) {
            System.err.println("ARENA_JOURNAL_CRASH_FAIL");
            failure.printStackTrace();
            server.halt(false);
        }
    }
}
