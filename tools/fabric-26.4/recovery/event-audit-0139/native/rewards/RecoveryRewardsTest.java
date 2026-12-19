package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

/** Run with javac and java only; no Minecraft instance or external data needed. */
public final class RecoveryRewardsTest {
    private static void require(boolean expected, String message) {
        if(!expected)throw new AssertionError(message);
    }

    private static void chargeChannel(){
        var channel=new ChargeChannel();
        var first=new UUID(1,1);
        var other=new UUID(2,2);
        String origin=new UUID(3,3).toString();
        String replacement=new UUID(4,4).toString();
        require(ChargeChannel.inRange(36) && !ChargeChannel.inRange(36.001) && !ChargeChannel.inRange(Double.NaN),
                "incorrect charging range");
        channel.start(first,origin);
        for(int tick=1;tick<ChargeChannel.TICKS;tick++){
            require(channel.advance(first,origin)==ChargeChannel.Progress.HOLDING,"charge completed before tick 300");
        }
        require(channel.advance(other,origin)==ChargeChannel.Progress.CANCELLED,"channel leaked between players");
        require(channel.advance(first,origin)==ChargeChannel.Progress.COMPLETE,"continuous hold did not deliver on tick 300");
        require(channel.advance(first,origin)==ChargeChannel.Progress.CANCELLED,"same hold delivered twice");
        channel.start(first,origin);
        require(channel.advance(first,replacement)==ChargeChannel.Progress.CANCELLED,"swapped charge accepted");
        require(channel.advance(first,origin)==ChargeChannel.Progress.CANCELLED,"swapped charge resumed");
        channel.start(first,origin);
        channel.advance(first,origin);
        require(channel.remove(first),"damage could not cancel active charging");
        require(channel.advance(first,origin)==ChargeChannel.Progress.CANCELLED,"charging continued after interruption");
    }

    public static void main(String[] args) throws IOException {
        chargeChannel();
        var dir=Files.createTempDirectory("rift-recovery");
        var checkpoint=dir.resolve("run");
        var queueFile=dir.resolve("pending.tsv");
        var blocked=dir.resolve("blocked");
        var ledgerFile=blocked.resolve("ledger");
        var player=new UUID(1,2);
        try {
            for(String phase:List.of("BOSS_ACTIVE","BOSS_FINISH","VICTORY_PROCESSING")){
                var live=RunState.fresh(707,List.of(player));
                live.wave=8;live.phase=phase;live.save(checkpoint);
                // Old checkpoints did not have a persisted death receipt.
                Files.writeString(checkpoint,Files.readString(checkpoint).replace("defeated=false",""));
                var restored=RunState.load(checkpoint);
                restored.phase="RECOVERY_REQUIRED";restored.save(checkpoint);
                var afterSecondRestart=RunState.load(checkpoint);
                require(afterSecondRestart.shouldResumeVictory()==!phase.equals("BOSS_ACTIVE"),
                        "interrupted "+phase+" resumed the wrong part of the encounter");
                require(afterSecondRestart.generation==707 && afterSecondRestart.roster.contains(player),
                        "recovery changed the attempt identity");
            }

            for(int wave=1;wave<=7;wave++){
                var live=RunState.fresh(707,List.of(player));
                live.wave=wave;live.target=switch(wave){case 4,5->6;case 6->7;case 7->4;default->3;};
                live.progress=live.target-1;live.deliveries=2;live.ramPlate=0;
                require(!live.waveObjectiveComplete(),"incomplete wave "+wave+" was accepted");
                live.progress=live.target;live.deliveries=3;
                require(wave!=6 || !live.waveObjectiveComplete(),"naked but undefeated ram counted as a win");
                live.ramDefeated=wave==6;live.save(checkpoint);
                // V requires a current authoritative fog receipt. VII retains backwards
                // compatibility for old fully cleared attempts with no trial receipt.
                if(wave==5)
                    require(!RunState.load(checkpoint).waveObjectiveComplete(),"scalar progress bypassed fog receipt");
                else
                    require(RunState.load(checkpoint).waveObjectiveComplete(),"completed wave "+wave+" was replayed");
                if(wave==7){
                    // An absent legacy receipt is not the same as a present, malformed receipt.
                    Files.writeString(checkpoint,Files.readString(checkpoint)+"\ntrial7.receipt=INVALID\n");
                    try{
                        RunState.load(checkpoint);
                        throw new AssertionError("present corrupt Wave VII receipt was treated as legacy");
                    }catch(RunState.BadTrialReceipt expected){
                        require(expected.identity.generation==707,"corrupt receipt lost recovery identity");
                    }
                }
            }

            // The death receipt can precede the next tick that starts the cinematic.
            var defeated=RunState.fresh(707,List.of(player));
            defeated.wave=8;defeated.phase="BOSS_ACTIVE";defeated.defeated=true;
            String origin=new UUID(3,3).toString();
            defeated.deliveredCharges.add(origin);
            defeated.save(checkpoint);
            var withReceipt=RunState.load(checkpoint);
            require(withReceipt.shouldResumeVictory(),"lost confirmed lethal hit");
            require(withReceipt.deliveredCharges.contains(origin),"consumed charge was usable after reconnect");

            Files.writeString(blocked,"not a directory");
            var pending=new PendingRewards(queueFile);
            var ledger=new RewardLedger(ledgerFile);
            var key="707:"+player+":boss";
            var bundle=List.of(new PendingRewards.Stack("DIAMOND",16),new PendingRewards.Stack("SEAL",1));
            try {
                pending.queueAward(ledger,player,key,bundle);
                throw new AssertionError("unwritable ledger accepted an award");
            } catch(IOException expected) {
                require(!ledger.paid(key),"failed ledger write consumed the reward");
                require(new PendingRewards(queueFile).forPlayer(player).getFirst().stacks().equals(bundle),
                        "reward details did not survive the ledger write failure");
            }

            Files.delete(blocked);
            pending=new PendingRewards(queueFile);ledger=new RewardLedger(ledgerFile);
            require(pending.queueAward(ledger,player,key,bundle),"retry did not record earned reward");
            require(!pending.queueAward(ledger,player,key,bundle) && pending.size()==1,
                    "retry queued duplicate reward");
            require(pending.reserve(key),"delivery was not reserved");
            pending=new PendingRewards(queueFile);
            require(pending.needsReview(key) && !pending.reserve(key),
                    "uncertain delivery replayed after restart");
            require(pending.complete(key),"delivery completion failed");
            require(!pending.queueAward(new RewardLedger(ledgerFile),player,key,bundle) && pending.size()==0,
                    "completed reward could be replayed");
        } finally {
            Files.deleteIfExists(ledgerFile);Files.deleteIfExists(blocked);
            Files.deleteIfExists(queueFile);Files.deleteIfExists(checkpoint);
            Files.delete(dir);
        }
        System.out.println("Rift charge channel, victory recovery and durable reward queue OK");
    }
}
