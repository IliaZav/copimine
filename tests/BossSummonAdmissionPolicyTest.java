import me.copimine.endevent.domain.BossSummonAdmissionPolicy;
import me.copimine.endevent.domain.BossPhase;

/**
 * Master contract 14.6: "There must be NO skeleton towers or skeleton archer
 * turrets in any boss phase. The only approved skeleton-on-pillar mechanic is in
 * Wave 6."
 *
 * <p>This is written as an admission gate rather than a grep, because the defect
 * it prevents is silent: a summon helper reused for the boss would quietly put a
 * skeleton on a pillar back into a phase the player is fighting.</p>
 */
public final class BossSummonAdmissionPolicyTest {
    private static int failures = 0;

    public static void main(String[] args) {
        for (BossPhase phase : BossPhase.values()) {
            check("no skeleton towers in " + phase,
                    !BossSummonAdmissionPolicy.allowsSkeletonTower(phase));
            check("no skeleton archer turret in " + phase,
                    !BossSummonAdmissionPolicy.allowsSkeletonArcherTurret(phase));
            check("no pillar-mounted skeleton in " + phase,
                    !BossSummonAdmissionPolicy.allowsPillarSkeleton(phase));
            check("no skeleton summon at all in " + phase,
                    !BossSummonAdmissionPolicy.allowsSkeletonSummon(phase, "SKELETON"));
        }
        check("a null phase admits nothing",
                !BossSummonAdmissionPolicy.allowsSkeletonTower(null)
                        && !BossSummonAdmissionPolicy.allowsPillarSkeleton(null)
                        && !BossSummonAdmissionPolicy.allowsSkeletonSummon(null, "SKELETON"));
        check("a null entity admits nothing",
                !BossSummonAdmissionPolicy.allowsSkeletonSummon(BossPhase.OVERLOAD, null));

        // Ordinary pressure summons stay legal, so the gate is not a blanket ban.
        check("a spider servant is still allowed",
                BossSummonAdmissionPolicy.allowsSummon(BossPhase.RIFT, "SPIDER"));
        check("an enderman servant is still allowed",
                BossSummonAdmissionPolicy.allowsSummon(BossPhase.OVERLOAD, "ENDERMAN"));
        check("a decoy archetype is still allowed as ordinary pressure",
                BossSummonAdmissionPolicy.allowsSummon(BossPhase.OVERLOAD, "BOSS_DECOY"));
        check("skeletons are refused by the general admission",
                !BossSummonAdmissionPolicy.allowsSummon(BossPhase.OVERLOAD, "SKELETON"));
        check("case and padding do not bypass the refusal",
                !BossSummonAdmissionPolicy.allowsSummon(BossPhase.OVERLOAD, "  skeleton  ")
                        && !BossSummonAdmissionPolicy.allowsSummon(BossPhase.OVERLOAD, "Skeleton"));
        // A forbidden ARCHETYPE id must be recognised through padding and case
        // too; otherwise " skeleton_tower " walks straight through the gate.
        check("a forbidden archetype id is normalised before the check",
                !BossSummonAdmissionPolicy.allowsSummon(BossPhase.RIFT, " skeleton_tower ")
                        && !BossSummonAdmissionPolicy.allowsSummon(
                        BossPhase.RIFT, "Skeleton_Archer_Turret")
                        && !BossSummonAdmissionPolicy.allowsSummon(
                        BossPhase.OVERLOAD, "PILLAR_SKELETON"));
        check("stray and wither skeleton variants are refused too",
                !BossSummonAdmissionPolicy.allowsSummon(BossPhase.RIFT, "STRAY")
                        && !BossSummonAdmissionPolicy.allowsSummon(BossPhase.RIFT, "WITHER_SKELETON"));
        // A silhouette is irrelevant: ANY entity whose type says "skeleton"
        // (a skeleton jockey, a future variant) is refused, because the hazard
        // is "a skeleton on a pillar", not one exact entity id.
        check("an unlisted skeleton variant is still refused",
                !BossSummonAdmissionPolicy.allowsSummon(BossPhase.OVERLOAD, "SKELETON_JOCKEY")
                        && !BossSummonAdmissionPolicy.allowsSkeletonSummon(
                        BossPhase.OVERLOAD, "PARched_SKELETON"));
        // Padding and mixed case are normalised on the entity side too.
        check("padding does not bypass the skeleton refusal",
                !BossSummonAdmissionPolicy.allowsSkeletonSummon(BossPhase.OVERLOAD, "  Skeleton  ")
                        && !BossSummonAdmissionPolicy.allowsSkeletonSummon(
                        BossPhase.OVERLOAD, "withER_skeleton"));
        // A null phase must not become a wildcard that admits everything.
        check("a null phase is refused by the general admission",
                !BossSummonAdmissionPolicy.allowsSummon(null, "SPIDER")
                        && !BossSummonAdmissionPolicy.allowsSummon(null, "SKELETON"));
        check("a blank archetype is refused",
                !BossSummonAdmissionPolicy.allowsSummon(BossPhase.OVERLOAD, "   "));

        // Wave 6 owns the only approved skeleton-on-pillar mechanic.
        check("the Wave 6 pillar mechanic is explicitly out of scope",
                BossSummonAdmissionPolicy.WAVE_SIX_PILLAR_MECHANIC_OWNER == 6);
        check("the policy names the forbidden archetypes for the log",
                BossSummonAdmissionPolicy.forbiddenArchetypes().contains("SKELETON_TOWER"));

        // V6 9E.06 asks for ONE mobile ground Wither Skeleton in Phase 4. That is
        // a different thing from a skeleton on a structure, so it gets its own
        // entry point - and that entry point must stay exactly as narrow.
        check("the Phase 4 infernal Wither Skeleton is admitted",
                BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "WITHER_SKELETON"));
        check("its padding and case are normalised",
                BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "  wither_skeleton  "));
        check("it is refused in every other phase",
                !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(BossPhase.RIFT, "WITHER_SKELETON")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.AWAKENING, "WITHER_SKELETON")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.LAST_SEAL, "WITHER_SKELETON")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(null, "WITHER_SKELETON"));
        check("it cannot admit any other skeleton variant",
                !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(BossPhase.OVERLOAD, "SKELETON")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "STRAY")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "SKELETON_HORSE")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "BOGGED"));
        check("it cannot admit a structural or non-skeleton archetype",
                !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "SKELETON_TOWER")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "PILLAR_SKELETON")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "MAGMA_CUBE")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, "   ")
                        && !BossSummonAdmissionPolicy.allowsInfernalMobileSummon(
                        BossPhase.OVERLOAD, null));
        // The generic gate is unchanged: the reconciliation is not a hole in it.
        check("the generic skeleton refusal is untouched by the Phase 4 exception",
                !BossSummonAdmissionPolicy.allowsSummon(BossPhase.OVERLOAD, "WITHER_SKELETON")
                        && !BossSummonAdmissionPolicy.allowsSkeletonSummon(
                        BossPhase.OVERLOAD, "WITHER_SKELETON"));

        System.out.println(failures == 0 ? "OK" : "FAILURES " + failures);
        if (failures != 0) System.exit(1);
    }

    private static void check(String name, boolean condition) {
        if (!condition) {
            System.out.println("FAIL " + name);
            failures++;
        }
    }
}