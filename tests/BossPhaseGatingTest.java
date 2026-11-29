import java.util.List;

import me.copimine.endevent.domain.BossEdgeVolleyPolicy;
import me.copimine.endevent.domain.BossPhase;
import me.copimine.endevent.domain.BossPhasePolicy;
import me.copimine.endevent.domain.EndRiftAiPolicy;
import me.copimine.endevent.domain.EndRiftAiPolicy.BossSpell;

/**
 * Asserts the approved phase progression through the real selection path
 * ({@link EndRiftAiPolicy#chooseBossSpell}) instead of enum membership alone.
 */
public final class BossPhaseGatingTest {
    public static void main(String[] args) {
        for (BossPhase phase : BossPhase.values()) {
            List<BossSpell> pool = BossPhasePolicy.spellPool(phase);
            require(!pool.isEmpty(), phase + " must expose an authored spell pool");
            for (int cursor = 0; cursor < 64; cursor++) {
                BossSpell chosen = EndRiftAiPolicy.chooseBossSpell(pool, null, cursor);
                require(chosen != null && pool.contains(chosen),
                        phase + " selected " + chosen + " outside its pool");
            }
            if (pool.size() > 1) {
                for (int cursor = 0; cursor < 64; cursor++) {
                    BossSpell previous = pool.get(cursor % pool.size());
                    BossSpell chosen = EndRiftAiPolicy.chooseBossSpell(pool, previous, cursor);
                    require(chosen != previous,
                            phase + " repeated " + previous + " back to back");
                }
            }
        }

        List<BossSpell> awakening = BossPhasePolicy.spellPool(BossPhase.AWAKENING);
        for (BossSpell late : new BossSpell[]{
                BossSpell.RIFT_ARROWS, BossSpell.VOID_MARK, BossSpell.SUMMON_SERVANTS,
                BossSpell.BOSS_FIREBALL, BossSpell.ARENA_INFERNO, BossSpell.FINAL_STRIKE}) {
            require(!awakening.contains(late), "Awakening must not offer " + late);
        }

        List<BossSpell> hunt = BossPhasePolicy.spellPool(BossPhase.HUNT);
        for (BossSpell late : new BossSpell[]{
                BossSpell.SUMMON_SERVANTS, BossSpell.BOSS_FIREBALL,
                BossSpell.ARENA_INFERNO, BossSpell.FINAL_STRIKE}) {
            require(!hunt.contains(late), "Hunt must not offer " + late);
        }

        require(!BossPhasePolicy.spellPool(BossPhase.RIFT).contains(BossSpell.ARENA_INFERNO),
                "Inferno unlocks in Overload, not Rift");

        require(BossPhasePolicy.spellPool(BossPhase.OVERLOAD).contains(BossSpell.ARENA_INFERNO),
                "OVERLOAD must offer the completed Inferno");
        // The inferno ticker clears the cast on its first tick for any other
        // phase, so offering it in RAGE/LAST_SEAL burned a cooldown, journaled
        // the floor and flared for a single tick. Phase 4 keeps it.
        for (BossPhase phase : new BossPhase[]{BossPhase.RAGE, BossPhase.LAST_SEAL}) {
            require(!BossPhasePolicy.spellPool(phase).contains(BossSpell.ARENA_INFERNO),
                    phase + " must not offer Inferno (OVERLOAD-only)");
        }

        // Contract 15.3: the decoys are summoned through summonServants, which
        // SUMMON_SERVANTS dispatches. Rage offered every spell except that one,
        // so the decoys it was written for could never be summoned during the
        // only phase that owns them. This is the assertion that was missing.
        require(BossPhasePolicy.spellPool(BossPhase.RAGE).contains(BossSpell.SUMMON_SERVANTS),
                "Rage must offer SUMMON_SERVANTS or the Echo decoys are unreachable");

        for (BossPhase phase : new BossPhase[]{BossPhase.AWAKENING, BossPhase.HUNT,
                BossPhase.RIFT, BossPhase.OVERLOAD, BossPhase.RAGE}) {
            require(!BossPhasePolicy.spellPool(phase).contains(BossSpell.FINAL_STRIKE),
                    "Final Strike belongs to the Last Seal only (" + phase + ")");
        }
        require(BossPhasePolicy.spellPool(BossPhase.LAST_SEAL).contains(BossSpell.FINAL_STRIKE),
                "Last Seal must offer the Final Strike");
        require(BossPhasePolicy.spellPool(BossPhase.LAST_SEAL).contains(BossSpell.SMALL_KAGUNE),
                "Last Seal must expose the small melee Kagune summon");
        require(!BossPhasePolicy.spellPool(BossPhase.RIFT).contains(BossSpell.SMALL_KAGUNE),
                "the small Kagune summon belongs to LAST_SEAL only");
        // Owner decision of 2026-11-29: phase 5 (RAGE) is Echo-only. Every Kagune
        // role -- shield defenders, the guaranteed ambush grab, the ring stab and
        // the eruption -- belongs to LAST_SEAL, and the Echo decoy stays reachable.
        require(BossPhasePolicy.spellPool(BossPhase.RAGE).contains(BossSpell.SUMMON_SERVANTS),
                "Rage keeps the personal Echo decoy summon");
        for (BossSpell kagune : new BossSpell[]{BossSpell.SMALL_KAGUNE, BossSpell.AMBUSH_GRAB,
                BossSpell.KAGUNE_STAB, BossSpell.KAGUNE_ERUPTION}) {
            require(!BossPhasePolicy.spellPool(BossPhase.RAGE).contains(kagune),
                    "Rage is Echo-only and must not offer the Kagune ability " + kagune);
            require(BossPhasePolicy.spellPool(BossPhase.LAST_SEAL).contains(kagune),
                    "Last Seal must own the Kagune ability " + kagune);
        }

        for (BossPhase phase : new BossPhase[]{BossPhase.AWAKENING, BossPhase.HUNT,
                BossPhase.RIFT, BossPhase.OVERLOAD, BossPhase.RAGE}) {
            List<BossSpell> pool = BossPhasePolicy.spellPool(phase);
            require(pool.contains(BossSpell.MELEE_SWIPE), phase + " must keep the basic swipe");
        }
        require(!awakening.contains(BossSpell.CHEST_STRIKE) && !awakening.contains(BossSpell.GROUND_SLAM),
                "Awakening must not unlock the later grounded contact attacks");
        require(hunt.contains(BossSpell.CHEST_STRIKE) && !hunt.contains(BossSpell.GROUND_SLAM),
                "Hunt unlocks chest strike; ground slam starts in Rift");
        for (BossPhase phase : new BossPhase[]{BossPhase.RIFT, BossPhase.OVERLOAD, BossPhase.RAGE}) {
            List<BossSpell> pool = BossPhasePolicy.spellPool(phase);
            require(pool.contains(BossSpell.CHEST_STRIKE) && pool.contains(BossSpell.GROUND_SLAM),
                    phase + " must keep both later grounded contact attacks");
        }
        for (BossSpell contact : new BossSpell[]{BossSpell.MELEE_SWIPE,
                BossSpell.CHEST_STRIKE, BossSpell.GROUND_SLAM}) {
            require(!BossPhasePolicy.spellPool(BossPhase.LAST_SEAL).contains(contact),
                    "the hovering Last Seal must not use grounded contact ability " + contact);
        }

        require(BossPhasePolicy.spellPool(BossPhase.HUNT).contains(BossSpell.RIFT_ARROWS)
                        && !BossEdgeVolleyPolicy.allowsPhase(BossPhase.HUNT),
                "Hunt keeps the plain arrow volley; the corner volley unlocks later");
        // The edge-volley trigger lives in the RIFT_ARROWS branch, so phase
        // three must actually offer that spell or the ability is unreachable.
        require(BossPhasePolicy.spellPool(BossPhase.RIFT).contains(BossSpell.RIFT_ARROWS),
                "Rift must offer the arrow volley so the corner volley is reachable");
        require(!BossPhasePolicy.spellPool(BossPhase.LAST_SEAL).contains(BossSpell.RIFT_ARROWS),
                "the hovering Last Seal must not offer the edge volley");
        for (BossPhase phase : new BossPhase[]{BossPhase.RIFT, BossPhase.OVERLOAD, BossPhase.RAGE}) {
            require(BossEdgeVolleyPolicy.allowsPhase(phase),
                    phase + " must allow the corner volley");
        }
        long deadline = 1_000L + BossEdgeVolleyPolicy.COOLDOWN_MILLIS;
        require(BossEdgeVolleyPolicy.onCooldown(deadline - 1L, deadline),
                "the corner volley must stay gated for the whole cooldown");
        require(!BossEdgeVolleyPolicy.onCooldown(deadline, deadline),
                "the corner volley must unlock exactly at the deadline");

        System.out.println("BossPhaseGatingTest OK");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
