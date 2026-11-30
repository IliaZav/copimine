import java.util.List;
import java.util.UUID;
import me.copimine.endevent.domain.BossAbilityId;
import me.copimine.endevent.domain.BossBrain;
import me.copimine.endevent.domain.BossHazardBudget;
import me.copimine.endevent.domain.BossIntent;
import me.copimine.endevent.domain.BossPerceptionSnapshot;
import me.copimine.endevent.domain.BossPhase;
import me.copimine.endevent.domain.BossPhasePolicy;
import me.copimine.endevent.domain.EndRiftAiPolicy;

public final class BossAiSimulationTest {
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-000000000002");

    public static void main(String[] args) {
        BossBrain brain = new BossBrain();
        BossHazardBudget budget = new BossHazardBudget(BossHazardBudget.profileForPlayers(2));

        BossPerceptionSnapshot stacked = snapshot(
                BossPerceptionSnapshot.PlayerObservation.at(A, 0, 0, 0, 1.0, 5, true),
                BossPerceptionSnapshot.PlayerObservation.at(B, 2, 0, 0, 1.0, 5, true));
        BossBrain.Decision stackDecision = brain.decide(stacked,
                List.of(BossAbilityId.RIFT_PROJECTILE, BossAbilityId.VOID_BLAST),
                null, null, budget, 1L, 0);
        check(stackDecision.intent() == BossIntent.PUNISH_STACK, "stacked party must trigger anti-stack intent");
        check(stackDecision.ability().ability() == BossAbilityId.VOID_BLAST,
                "anti-stack intent must prefer Void Blast");
        brain.recordAccepted(stackDecision.ability().ability(), 1L);
        BossBrain.Decision rotatedDecision = brain.decide(stacked,
                List.of(BossAbilityId.RIFT_PROJECTILE, BossAbilityId.VOID_BLAST,
                        BossAbilityId.RIFT_ARROWS),
                stackDecision.ability().ability(), null, budget, 1L, 1);
        check(rotatedDecision.ability().ability() != stackDecision.ability().ability(),
                "accepted cast history must prevent repeating the same action");

        BossPerceptionSnapshot spread = snapshot(
                new BossPerceptionSnapshot.PlayerObservation(A, true, 1.0, 10, true,
                        true, 0, false, false, false, 0, 0, 0, 0, 0, 0, ""),
                new BossPerceptionSnapshot.PlayerObservation(B, true, 1.0, 10, true,
                        false, 0, false, false, false, 12, 0, 0, 0, 0, 0, ""));
        BossBrain.Decision spreadDecision = brain.decide(spread,
                List.of(BossAbilityId.RIFT_PROJECTILE, BossAbilityId.VOID_BLAST),
                null, null, budget, 1L, 0);
        check(spreadDecision.intent() == BossIntent.PUNISH_SPREAD,
                "spread party must trigger spread intent");

        BossPerceptionSnapshot noLos = new BossPerceptionSnapshot(
                BossPhase.RIFT, null, List.of(
                new BossPerceptionSnapshot.PlayerObservation(A, true, 1.0, 8, false,
                        false, 0, false, false, false, 0, 0, 0, 0, 0, 0, "")),
                new BossPerceptionSnapshot.Position(0, 0, 0),
                BossPerceptionSnapshot.HazardSnapshot.EMPTY, "", 1L, false);
        BossBrain.Decision noLosDecision = brain.decide(noLos,
                List.of(BossAbilityId.RIFT_PROJECTILE, BossAbilityId.REPOSITION),
                null, null, budget, 1L, 0);
        check(noLosDecision.ability().ability() == BossAbilityId.REPOSITION,
                "no line of sight must reject projectile and reposition");

        BossPerceptionSnapshot finalSealNoLos = new BossPerceptionSnapshot(
                BossPhase.LAST_SEAL, null, List.of(
                new BossPerceptionSnapshot.PlayerObservation(A, true, 1.0, 8, false,
                        false, 0, false, false, false, 0, 0, 0, 0, 0, 0, "")),
                new BossPerceptionSnapshot.Position(0, 0, 0),
                BossPerceptionSnapshot.HazardSnapshot.EMPTY, "", 1L, false);
        BossBrain.Decision finalSealDecision = brain.decide(finalSealNoLos,
                List.of(BossAbilityId.FINAL_STRIKE, BossAbilityId.BOSS_FIREBALL),
                null, A, budget, 1L, 0);
        check(finalSealDecision.ability().ability() == BossAbilityId.FINAL_STRIKE,
                "the long final-seal spell must still be selectable when the pinned boss has no direct line of sight");

        BossHazardBudget hardBudget = new BossHazardBudget(BossHazardBudget.profileForPlayers(2));
        check(hardBudget.reserve(A, BossHazardBudget.MechanicKind.MAJOR_GRAB, 1L).accepted(),
                "first hard control must reserve");
        check(!hardBudget.reserve(A, BossHazardBudget.MechanicKind.FINAL_STRIKE, 1L).accepted(),
                "second hard control on one player must be rejected");
        check(hardBudget.releaseGeneration(1L) == 1, "generation cleanup must release reservation");
        check(BossHazardBudget.arenaInfernoDurationTicks(400) == 400,
                "inferno duration must honor the configured 20 seconds");
        check(BossHazardBudget.arenaInfernoDurationTicks(0)
                        == BossHazardBudget.MIN_ARENA_INFERNO_TICKS,
                "inferno duration must clamp non-positive configuration");
        check(BossHazardBudget.arenaInfernoDurationTicks(99999)
                        == BossHazardBudget.MAX_ARENA_INFERNO_TICKS,
                "inferno duration must clamp runaway configuration");

        check(BossPhasePolicy.spellPool(BossPhase.OVERLOAD)
                        .contains(EndRiftAiPolicy.BossSpell.ARENA_INFERNO),
                "OVERLOAD must be able to cast the arena inferno");
        check(!BossPhasePolicy.spellPool(BossPhase.RIFT)
                        .contains(EndRiftAiPolicy.BossSpell.ARENA_INFERNO),
                "arena inferno must stay out of the RIFT phase");
        check(BossHazardBudget.arenaInfernoDurationTicks(400) == 400,
                "configured arena inferno must last the authored 400 ticks");

        BossPerceptionSnapshot.PlayerObservation survivor =
                new BossPerceptionSnapshot.PlayerObservation(B, true, 0.2, 6, true,
                        false, 3, true, true, false, 1, 0, 0, 0, 0, 0, "");
        BossBrain.Decision survivorDecision = brain.decide(
                new BossPerceptionSnapshot(BossPhase.OVERLOAD, null, List.of(survivor),
                        new BossPerceptionSnapshot.Position(0, 0, 0),
                        BossPerceptionSnapshot.HazardSnapshot.EMPTY, "", 1L, false),
                List.of(BossAbilityId.RIFT_PROJECTILE), null, B, budget, 1L, 0);
        check(survivorDecision.target().target().equals(B), "one survivor remains targetable");
        System.out.println("BossAiSimulationTest OK");
    }

    private static BossPerceptionSnapshot snapshot(BossPerceptionSnapshot.PlayerObservation... players) {
        return new BossPerceptionSnapshot(BossPhase.AWAKENING, null, List.of(players),
                new BossPerceptionSnapshot.Position(0, 0, 0),
                BossPerceptionSnapshot.HazardSnapshot.EMPTY, "", 1L, false);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
