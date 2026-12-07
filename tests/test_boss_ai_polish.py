"""Behavioral regressions for the Guardian's actual pure combat policies."""
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "copimine-end-event/src"


def run_probe(tmp_path, body):
    java = tmp_path / "BossAiPolishProbe.java"
    java.write_text("""import java.util.*;
import me.copimine.endevent.domain.*;
public class BossAiPolishProbe {
 static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
 public static void main(String[] args){
""" + body + "\n}}", encoding="utf-8")
    compile = subprocess.run(["javac", "-encoding", "UTF-8", "-sourcepath", str(SRC),
                              "-d", str(tmp_path), str(java)], capture_output=True, text=True)
    assert compile.returncode == 0, compile.stdout + compile.stderr
    run = subprocess.run(["java", "-cp", str(tmp_path), "BossAiPolishProbe"],
                         capture_output=True, text=True)
    assert run.returncode == 0, run.stdout + run.stderr


def test_final_seal_roles_are_reachable_by_the_real_brain(tmp_path):
    run_probe(tmp_path, """
      for(var spell:BossPhasePolicy.spellPool(BossPhase.LAST_SEAL))
        check(BossAbilityId.fromSpell(spell)!=null,"brain drops final-phase spell: "+spell);
      var grab=BossAbilityId.fromSpell(EndRiftAiPolicy.BossSpell.AMBUSH_GRAB);
      var small=BossAbilityId.fromSpell(EndRiftAiPolicy.BossSpell.SMALL_KAGUNE);
      check(grab.hardControl(),"ambush must reserve hard control");
      check(!small.hardControl(),"small melee summons cannot grab");
      check(grab.mechanic()!=small.mechanic(),"distinct Kagune roles share a hazard reservation");
    """)


def test_contact_moves_do_not_waste_casts_on_distant_targets(tmp_path):
    run_probe(tmp_path, """
      var id=new UUID(0,1);
      var player=BossPerceptionSnapshot.PlayerObservation.at(id,18,0,0,1,18,true);
      var scene=new BossPerceptionSnapshot(BossPhase.RIFT,null,List.of(player),
          new BossPerceptionSnapshot.Position(0,0,0),null,"",1,false);
      for(var ability:List.of(BossAbilityId.MELEE_SWIPE,BossAbilityId.GROUND_SLAM,BossAbilityId.CHEST_STRIKE)){
        var result=BossAbilitySelector.choose(scene,BossIntent.PRESSURE,id,null,
            List.of(ability),null,1,0);
        check(result.ability()==null,"out-of-range contact action selected: "+ability);
      }
    """)


def test_simultaneous_group_hits_do_not_break_a_valid_focus_lock(tmp_path):
    run_probe(tmp_path, """
      var focus=new UUID(0,1);var attacker=new UUID(0,2);
      long start=100_000,deadline=start+BossTargetPolicy.DEFAULT_LOCK_MILLIS;
      for(long now=start;now<deadline;now+=50){
        var result=BossGroupAggroPolicy.evaluate(List.of(
            new BossGroupAggroPolicy.Candidate(focus,true,true,now-20),
            new BossGroupAggroPolicy.Candidate(attacker,true,true,now)),
            focus,now,0,deadline,start);
        check(result.decision()==BossGroupAggroPolicy.Decision.HOLD,
            "group damage caused focus thrashing at elapsed "+(now-start));
        check(focus.equals(result.target()),"live locked focus changed");
        check(result.newLockUntilMillis()==deadline,"focus lock was extended");
      }
    """)


def test_health_perception_uses_player_maximum_and_clamps_invalid_values(tmp_path):
    run_probe(tmp_path, """
      check(BossPerceptionSnapshot.normalizedHealth(20,20)==1,"healthy player appears weak");
      check(BossPerceptionSnapshot.normalizedHealth(10,20)==0.5,"half-health player is misclassified");
      check(BossPerceptionSnapshot.normalizedHealth(50,40)==1,"overheal exceeds normalized range");
      check(BossPerceptionSnapshot.normalizedHealth(Double.NaN,20)==1,"invalid health creates a focus exploit");
      check(BossPerceptionSnapshot.normalizedHealth(10,0)==1,"invalid max creates a focus exploit");
    """)


def test_manual_spawn_alias_preserves_safety_arguments_without_mutating_input(tmp_path):
    run_probe(tmp_path, """
      String[] input={"SpAwN","BoSs","official","confirm"};
      var output=BossCommandPolicy.normalize(input);
      check(Arrays.equals(output,new String[]{"boss","spawn","official","confirm"}),"alias lost confirmation");
      check(input[0].equals("SpAwN"),"alias rewrote caller's input");
      check(Arrays.equals(BossCommandPolicy.normalize(new String[]{"boss","spawn"}),
          new String[]{"boss","spawn"}),"existing command changed");
      check(Arrays.equals(BossCommandPolicy.normalize(new String[]{"spawn","other"}),
          new String[]{"spawn","other"}),"unrelated command became boss spawn");
    """)


def test_final_phase_does_not_starve_pooled_cocoon_spells(tmp_path):
    """V7 §12.3 / V7-81: the final pool holds the cocoon family plus the grab.

    Owner decision 2026-12-07 (audit A05): the required temporary grab with the
    long throw is a selectable final cast, so it joins the pool next to the 5x5
    eruption, the three-wave ring (the SMALL_KAGUNE id is the ring dispatch, not
    the retired summon) and the scattered group strike. The old VOID_MARK /
    BOSS_FIREBALL / FINAL_STRIKE casts must not return as extra cocoon spells,
    every pooled family must be reachable in the chained brain, and the grab is
    one-per-attempt through its own receipt bit.
    """
    run_probe(tmp_path, """
      var a=new UUID(0,1);var b=new UUID(0,2);
      var choices=BossPhasePolicy.spellPool(BossPhase.LAST_SEAL).stream().map(BossAbilityId::fromSpell).toList();
      check(choices.contains(BossAbilityId.fromSpell(EndRiftAiPolicy.BossSpell.AMBUSH_GRAB)),
          "V7-81: the required temporary grab is missing from the final pool: "+choices);
      check(choices.size()==4,"the cocoon pool must hold the three pooled casts and the grab: "+choices);
      check(choices.contains(BossAbilityId.SMALL_KAGUNE)
          &&choices.contains(BossAbilityId.KAGUNE_STAB)
          &&choices.contains(BossAbilityId.KAGUNE_ERUPTION),
          "a pooled cocoon spell is missing: "+choices);
      check(!choices.contains(BossAbilityId.VOID_MARK)
          &&!choices.contains(BossAbilityId.BOSS_FIREBALL)
          &&!choices.contains(BossAbilityId.FINAL_STRIKE),
          "an old Last Seal cast returned as an extra cocoon spell: "+choices);
      var duel=new BossPerceptionSnapshot(BossPhase.LAST_SEAL,null,List.of(
          BossPerceptionSnapshot.PlayerObservation.at(a,7,0,0,1,7,true)),
          new BossPerceptionSnapshot.Position(0,0,0),null,"",1,false);
      var brain=new BossBrain();BossAbilityId previous=null;
      var seen=new LinkedHashSet<BossAbilityId>();
      for(int cursor=0;cursor<24;cursor++){
        var decision=brain.decide(duel,choices,previous,a,null,1,cursor);
        previous=decision.ability().ability();seen.add(previous);
        brain.recordAccepted(previous,1);
      }
      check(seen.contains(BossAbilityId.SMALL_KAGUNE)
          &&seen.contains(BossAbilityId.KAGUNE_STAB)
          &&seen.contains(BossAbilityId.KAGUNE_ERUPTION),
          "the live brain starves a cocoon family: "+seen);
      // KAGUNE_ERUPTION is the 5x5 grouped-ground spell: on a stacked scene its
      // designed bonus puts it on top of the kit.
      var near=new BossPerceptionSnapshot(BossPhase.LAST_SEAL,null,List.of(
          BossPerceptionSnapshot.PlayerObservation.at(a,7,0,0,1,7,true),
          BossPerceptionSnapshot.PlayerObservation.at(b,8,0,1,1,8,true)),
          new BossPerceptionSnapshot.Position(0,0,0),null,"",1,false);
      var eruption=BossAbilityId.KAGUNE_ERUPTION;
      var grouped=BossAbilitySelector.choose(near,BossIntent.PUNISH_STACK,a,null,choices,null,1,0);
      check(grouped.ability()==eruption&&grouped.score()>=17.0,
          "the grouped eruption bonus no longer leads: "+grouped.ability()+" "+grouped.score());
      var groupedBrain=new BossBrain();
      check(groupedBrain.decide(near,choices,null,a,null,1,0).ability().ability()==eruption,
          "the live brain drops the grouped eruption lead");
    """)


def test_retired_abilities_stay_outside_the_ground_fight_pools(tmp_path):
    """HUNT/RAGE removal fence plus the V7-81 grab placement.

    No pool may re-offer a retired mechanic. The one deliberate exception is the
    temporarily grabbed AMBUSH_GRAB: the final fight requires it (owner decision
    2026-12-07, audit A05), so it lives in LAST_SEAL only and nowhere else.
    """
    run_probe(tmp_path, """
      for(var phase:BossPhase.values()){
        var pool=BossPhasePolicy.spellPool(phase);
        boolean lastSeal=phase==BossPhase.LAST_SEAL;
        check(pool.contains(EndRiftAiPolicy.BossSpell.AMBUSH_GRAB)==lastSeal,
            "V7-81: the grab belongs to the final phase only, drifted in "+phase);
        check(pool.contains(EndRiftAiPolicy.BossSpell.SMALL_KAGUNE)==lastSeal,
            "the SMALL_KAGUNE id is the LAST_SEAL ring dispatch only, drifted in "+phase);
      }
      var cocoon=BossPhasePolicy.spellPool(BossPhase.LAST_SEAL);
      for(var old:List.of(EndRiftAiPolicy.BossSpell.VOID_MARK,
          EndRiftAiPolicy.BossSpell.BOSS_FIREBALL,EndRiftAiPolicy.BossSpell.FINAL_STRIKE)){
        check(!cocoon.contains(old),"old Last Seal cast returned to the cocoon: "+old);
      }
      for(var spell:BossPhasePolicy.spellPool(BossPhase.LAST_SEAL)){
        check(BossAbilityId.fromSpell(spell)!=null,"brain drops final-phase spell: "+spell);
      }
    """)


def test_signature_chest_beam_is_reachable_and_preferred_in_its_phases(tmp_path):
    """V7 §12.4: the ordinary chest beam lives in RIFT and OVERLOAD.

    It is a separate ability from the 20-second cocoon beam, so it must stay
    pooled in both ground-fight phases and actually win a decision when it is
    off cooldown.
    """
    run_probe(tmp_path, """
      var beam=BossAbilityId.fromSpell(EndRiftAiPolicy.BossSpell.CHEST_BEAM);
      check(beam!=null,"the section-7 chest beam has no brain ability id");
      for(var phase:BossPhase.values()){
        var inPool=BossPhasePolicy.spellPool(phase).contains(EndRiftAiPolicy.BossSpell.CHEST_BEAM);
        boolean allowed=phase==BossPhase.RIFT||phase==BossPhase.OVERLOAD;
        check(inPool==allowed,"ordinary chest beam availability drifted for "+phase);
      }
      var id=new UUID(0,1);
      var scene=new BossPerceptionSnapshot(BossPhase.RIFT,null,List.of(
          BossPerceptionSnapshot.PlayerObservation.at(id,14,0,0,1,14,true)),
          new BossPerceptionSnapshot.Position(0,0,0),null,"",1,false);
      var pool=BossPhasePolicy.spellPool(BossPhase.RIFT).stream().map(BossAbilityId::fromSpell)
          .filter(java.util.Objects::nonNull).toList();
      var result=BossAbilitySelector.choose(scene,BossIntent.PUNISH_SPREAD,id,null,pool,null,1,0);
      check(result.ability()==beam,
          "the signature ultimate is never selected when off cooldown: "+result.ability());
      var brain=new BossBrain();var seen=new HashSet<BossAbilityId>();BossAbilityId previous=null;
      for(int cursor=0;cursor<20;cursor++){
        var decision=brain.decide(scene,pool,previous,id,null,1,cursor);
        previous=decision.ability().ability();seen.add(previous);
        brain.recordAccepted(previous,1);
      }
      check(seen.contains(beam),"chest beam starved out of the live pulse: "+seen);
      check(seen.size()>1,"the ultimate must not monopolise every decision: "+seen);
      // And it must remain castable while the OVERLOAD floor is burning.
      var burning=new BossPerceptionSnapshot(BossPhase.OVERLOAD,null,List.of(
          BossPerceptionSnapshot.PlayerObservation.at(id,14,0,0,1,14,true)),
          new BossPerceptionSnapshot.Position(0,0,0),null,"",1,false);
      var overloadPool=BossPhasePolicy.spellPool(BossPhase.OVERLOAD).stream().map(BossAbilityId::fromSpell)
          .filter(java.util.Objects::nonNull).toList();
      var burningBrain=new BossBrain();BossAbilityId burningPrevious=null;
      boolean castable=false;
      for(int cursor=0;cursor<20;cursor++){
        var decision=burningBrain.decide(burning,overloadPool,burningPrevious,id,null,1,cursor);
        burningPrevious=decision.ability().ability();
        if(burningPrevious==beam)castable=true;
        burningBrain.recordAccepted(burningPrevious,1);
      }
      check(castable,"the ordinary beam never casts during OVERLOAD");
    """)


def test_overload_servants_are_reachable_by_the_real_selector(tmp_path):
    run_probe(tmp_path, """
      var servants=BossAbilityId.fromSpell(EndRiftAiPolicy.BossSpell.SUMMON_SERVANTS);
      check(servants!=null,"the overload servants have no brain ability id");
      check(BossPhasePolicy.spellPool(BossPhase.OVERLOAD).contains(EndRiftAiPolicy.BossSpell.SUMMON_SERVANTS),
          "OVERLOAD must offer SUMMON_SERVANTS or the servants are unreachable");
      check(!BossPhasePolicy.spellPool(BossPhase.RIFT).contains(EndRiftAiPolicy.BossSpell.SUMMON_SERVANTS),
          "servants must stay the finite OVERLOAD mechanic, not a RIFT spell");
      var id=new UUID(0,1);
      var scene=new BossPerceptionSnapshot(BossPhase.OVERLOAD,null,List.of(
          BossPerceptionSnapshot.PlayerObservation.at(id,15,0,0,1,15,true)),
          new BossPerceptionSnapshot.Position(0,0,0),null,"",1,false);
      var pool=BossPhasePolicy.spellPool(BossPhase.OVERLOAD).stream().map(BossAbilityId::fromSpell)
          .filter(java.util.Objects::nonNull).toList();
      // The finite servant cast is the SUMMON mechanic. The live OVERLOAD
      // intent is RANGED_PRESSURE, where a ranged ability legitimately
      // outscores it; the reachability contract is that the pooled servant
      // cast wins the selector under its own intent and stays off cooldown
      // bounded by the five-decoy cap.
      var chosen=BossAbilitySelector.choose(scene,BossIntent.SUMMON,id,null,pool,null,1,0);
      check(chosen.ability()==servants,
          "the OVERLOAD servants lose even to their own SUMMON intent: "+chosen.ability());
      var defaultIntent=BossIntentSelector.choose(scene);
      var underDefault=BossAbilitySelector.choose(scene,defaultIntent,id,null,pool,null,1,0);
      check(underDefault.ability()!=null,
          "the OVERLOAD pool under its own intent selects nothing");
    """)
