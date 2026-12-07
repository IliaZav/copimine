import java.util.List;

import me.copimine.endevent.domain.BossEdgeVolleyPolicy;
import me.copimine.endevent.domain.BossPhase;
import me.copimine.endevent.domain.BossPhasePolicy;
import me.copimine.endevent.domain.EndRiftAiPolicy;
import me.copimine.endevent.domain.EndRiftAiPolicy.BossSpell;

/**
 * Asserts the approved four-phase progression (master spec 9.1) through the
 * real selection path ({@link EndRiftAiPolicy#chooseBossSpell}) instead of enum
 * membership alone.
 *
 * <p>The six-phase ladder was replaced: AWAKENING 100–70 %, RIFT 70–50 %,
 * OVERLOAD 50–30 % and LAST_SEAL 30–0 %. HUNT's arrows, void mark and chest
 * strike fold into the RIFT ground fight; RAGE's faster kit folds into
 * OVERLOAD together with its inferno and servants.</p>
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

        // ---- AWAKENING: a heavy, slow opening with limited ranged mixes ------
        List<BossSpell> awakening = BossPhasePolicy.spellPool(BossPhase.AWAKENING);
        for (BossSpell late : new BossSpell[]{
                BossSpell.RIFT_ARROWS, BossSpell.VOID_MARK, BossSpell.SUMMON_SERVANTS,
                BossSpell.BOSS_FIREBALL, BossSpell.ARENA_INFERNO, BossSpell.FINAL_STRIKE,
                BossSpell.CHEST_STRIKE, BossSpell.GROUND_SLAM}) {
            require(!awakening.contains(late), "Awakening must not offer " + late);
        }
        require(awakening.contains(BossSpell.MELEE_SWIPE),
                "Awakening must keep the basic swipe");

        // ---- RIFT: the ground fight. Void mark, arrows, fireball and the -----
        // ---- first grounded contact (chest strike) arrive here. ------------
        List<BossSpell> rift = BossPhasePolicy.spellPool(BossPhase.RIFT);
        for (BossSpell late : new BossSpell[]{
                BossSpell.SUMMON_SERVANTS, BossSpell.ARENA_INFERNO, BossSpell.GROUND_SLAM,
                BossSpell.FINAL_STRIKE, BossSpell.SMALL_KAGUNE, BossSpell.AMBUSH_GRAB,
                BossSpell.KAGUNE_STAB, BossSpell.KAGUNE_ERUPTION}) {
            require(!rift.contains(late), "Rift must not offer " + late);
        }
        for (BossSpell early : new BossSpell[]{
                BossSpell.VOID_MARK, BossSpell.RIFT_ARROWS, BossSpell.BOSS_FIREBALL,
                BossSpell.MELEE_SWIPE, BossSpell.CHEST_STRIKE}) {
            require(rift.contains(early), "Rift must offer " + early);
        }

        // ---- OVERLOAD: heat, servants and the full ground kit ---------------
        List<BossSpell> overload = BossPhasePolicy.spellPool(BossPhase.OVERLOAD);
        require(overload.contains(BossSpell.ARENA_INFERNO),
                "OVERLOAD must offer the completed Inferno");
        // The inferno ticker clears the cast on its first tick for any other
        // phase, so offering it elsewhere burned a cooldown for a one-tick flare.
        for (BossPhase phase : new BossPhase[]{BossPhase.AWAKENING, BossPhase.RIFT,
                BossPhase.LAST_SEAL}) {
            require(!BossPhasePolicy.spellPool(phase).contains(BossSpell.ARENA_INFERNO),
                    phase + " must not offer Inferno (OVERLOAD-only)");
        }
        require(overload.contains(BossSpell.SUMMON_SERVANTS),
                "OVERLOAD must offer SUMMON_SERVANTS or the servants are unreachable");
        require(overload.contains(BossSpell.CHEST_STRIKE)
                        && overload.contains(BossSpell.GROUND_SLAM),
                "OVERLOAD keeps both grounded contact attacks");
        require(!overload.contains(BossSpell.FINAL_STRIKE),
                "Final Strike belongs to the Last Seal only");

        // ---- LAST_SEAL: the hovering cocoon --------------------------------
        List<BossSpell> lastSeal = BossPhasePolicy.spellPool(BossPhase.LAST_SEAL);
        // V7 §12.3: exactly four cocoon abilities. Three are pooled here and
        // the 20-second chest beam is the separate CocoonBeam subsystem.
        require(lastSeal.contains(BossSpell.KAGUNE_ERUPTION),
                "Last Seal must offer the 5x5 Kagune eruption");
        require(lastSeal.contains(BossSpell.KAGUNE_STAB),
                "Last Seal must offer the scattered group strike");
        require(lastSeal.contains(BossSpell.SMALL_KAGUNE),
                "Last Seal must offer the ring dispatch under the SMALL_KAGUNE id");
        require(!lastSeal.contains(BossSpell.CHEST_BEAM),
                "the cocoon beam is a separate subsystem, not a pooled cast");
        for (BossSpell old : new BossSpell[]{BossSpell.VOID_MARK,
                BossSpell.BOSS_FIREBALL, BossSpell.FINAL_STRIKE}) {
            require(!lastSeal.contains(old),
                    "an old Last Seal cast returned as an extra cocoon spell: " + old);
        }
        // A05/V7-81 (owner decision 2026-12-07): the cocoon ambush grab is back
        // in the pool. It is not a fourth spell the brain schedules freely: it
        // is admitted only while the cocoon is intact and the hazard and ring
        // slots are free, once per attempt.
        require(lastSeal.contains(BossSpell.AMBUSH_GRAB),
                "the Last Seal must offer the ambush grab again");
        require(lastSeal.size() == 4,
                "the cocoon pool must hold the three cocoon casts and the grab");
        for (BossSpell kagune : new BossSpell[]{BossSpell.KAGUNE_STAB,
                BossSpell.KAGUNE_ERUPTION, BossSpell.SMALL_KAGUNE}) {
            require(!overload.contains(kagune) && !rift.contains(kagune),
                    "only LAST_SEAL may offer the Kagune ability " + kagune);
        }
        for (BossSpell contact : new BossSpell[]{BossSpell.MELEE_SWIPE,
                BossSpell.CHEST_STRIKE, BossSpell.GROUND_SLAM}) {
            require(!lastSeal.contains(contact),
                    "the hovering Last Seal must not use grounded contact ability " + contact);
        }

        // ---- Edge volley ---------------------------------------------------
        require(rift.contains(BossSpell.RIFT_ARROWS)
                        && BossEdgeVolleyPolicy.allowsPhase(BossPhase.RIFT),
                "Rift owns the arrow volley and the corner volley unlocks here");
        require(!lastSeal.contains(BossSpell.RIFT_ARROWS),
                "the hovering Last Seal must not offer the edge volley");
        for (BossPhase phase : new BossPhase[]{BossPhase.RIFT, BossPhase.OVERLOAD}) {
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
