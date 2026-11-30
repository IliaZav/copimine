import java.util.List;
import java.util.UUID;
import me.copimine.endevent.domain.BossPhase;
import me.copimine.endevent.domain.EliteAbilityPolicy;
import me.copimine.endevent.domain.EndRiftAiPolicy;

public final class EndRiftAiPolicyTest {
    public static void main(String[] args) {
        testCanonicalBossPhaseBoundaries();
        testFairTargetRotationAvoidsRecentTargets();
        testWaveTargetMemoryIsBoundedAndNewestFirst();
        testBossSpellRotationAvoidsImmediateRepeat();
        testEveryBossSpellHasRussianDisplayName();
        testEliteAbilitiesBelongToTheirWaves();
        System.out.println("EndRiftAiPolicyTest OK");
    }

    private static void testCanonicalBossPhaseBoundaries() {
        // Master spec 9.1: exactly four phases at 70/50/30 percent.
        check(BossPhase.forHealth(2500.0D, 2500.0D) == BossPhase.AWAKENING,
                "full-health boss must start in awakening");
        check(BossPhase.forHealth(1750.0D, 2500.0D) == BossPhase.RIFT,
                "boss must enter rift at or below 70 percent");
        check(BossPhase.forHealth(1250.0D, 2500.0D) == BossPhase.OVERLOAD,
                "boss must enter overload at or below 50 percent");
        check(BossPhase.forHealth(750.0D, 2500.0D) == BossPhase.LAST_SEAL,
                "boss must enter the last seal at or below 30 percent");
    }

    private static void testFairTargetRotationAvoidsRecentTargets() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        EndRiftAiPolicy.TargetChoice choice = EndRiftAiPolicy.chooseFairTarget(
                List.of(first, second, third), first, List.of(second), 0);
        check(choice.target().equals(third), "boss must prefer a target outside current and recent memory");
        check(choice.nextCursor() == 1, "target cursor must advance after a successful choice");
    }

    private static void testBossSpellRotationAvoidsImmediateRepeat() {
        EndRiftAiPolicy.BossSpell first = EndRiftAiPolicy.chooseBossSpell(
                List.of(EndRiftAiPolicy.BossSpell.VOID_BLAST,
                        EndRiftAiPolicy.BossSpell.RIFT_PROJECTILE), null, 0);
        EndRiftAiPolicy.BossSpell second = EndRiftAiPolicy.chooseBossSpell(
                List.of(EndRiftAiPolicy.BossSpell.VOID_BLAST,
                        EndRiftAiPolicy.BossSpell.RIFT_PROJECTILE), first, 0);
        check(first == EndRiftAiPolicy.BossSpell.VOID_BLAST,
                "spell rotation must be deterministic for the first cast");
        check(second == EndRiftAiPolicy.BossSpell.RIFT_PROJECTILE,
                "boss must not immediately repeat a spell");
    }

    private static void testWaveTargetMemoryIsBoundedAndNewestFirst() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        UUID fourth = UUID.randomUUID();
        List<UUID> remembered = EndRiftAiPolicy.rememberTarget(
                List.of(third, second, first), fourth, 3);
        check(remembered.size() == 3, "wave target memory must stay within its configured bound");
        check(remembered.get(0).equals(fourth), "newest wave target must be stored first");
        check(remembered.get(1).equals(third), "older wave targets must retain their order");
        check(!remembered.contains(first), "oldest wave target must be evicted at the bound");
        check(EndRiftAiPolicy.rememberTarget(remembered, fourth, 3).equals(remembered),
                "reselecting a target must not create duplicate memory entries");
        check(EndRiftAiPolicy.rememberTarget(remembered, fourth, 0).isEmpty(),
                "zero target-memory bound must disable memory safely");
    }

    private static void testEveryBossSpellHasRussianDisplayName() {
        String[] expected = {
            "Взрыв Бездны",
            "Снаряд Разлома",
            "Клеймо Пустоты",
            "Шквал Стрел Разлома",
            "Призыв слуг Разлома",
            "Пламя Разлома",
            "Огненный шар Разлома",
            "Взмах когтя",
            "Удар в грудь",
            "Удар по земле",
            "Приговор Разлома",
            "Засада из-под земли",
            "Кольцо кагуне",
            "Копьё кагуне",
            "Извержение кагуне",
            "Луч Ядра"
        };
        EndRiftAiPolicy.BossSpell[] spells = EndRiftAiPolicy.BossSpell.values();
        check(spells.length == expected.length, "boss spell list changed without updating display names");
        for (int index = 0; index < spells.length; index++) {
            check(spells[index].displayName().equals(expected[index]),
                    "boss spell must expose the agreed Russian display name");
            check(!spells[index].displayName().equals(spells[index].id()),
                    "player-facing spell name must not be the internal spell ID");
        }
    }

    private static void testEliteAbilitiesBelongToTheirWaves() {
        check(EliteAbilityPolicy.activeCastForWave(3, EliteAbilityPolicy.Role.ENDERMAN)
                        == EliteAbilityPolicy.Ability.RIFT_BOLT,
                "Wave 3 Endermen use only Rift Bolt");
        check(EliteAbilityPolicy.activeCastForWave(5, EliteAbilityPolicy.Role.ENDERMAN)
                        == EliteAbilityPolicy.Ability.DRAGON_BREATH,
                "Wave 5 Endermen use only Dragon Breath");
        check(EliteAbilityPolicy.activeCastForWave(6, EliteAbilityPolicy.Role.ENDERMAN)
                        == EliteAbilityPolicy.Ability.VOID_BURST,
                "Wave 6 pressure Endermen use only Void Burst");
        for (EliteAbilityPolicy.Role role : EliteAbilityPolicy.Role.values()) {
            check(EliteAbilityPolicy.activeCastForWave(7, role) == null,
                    "Wave 7 must not assign a generic cast to " + role);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
