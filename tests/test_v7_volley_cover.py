from pathlib import Path
import os
import subprocess

from tests.test_wave7_named_trial_warning_audio_runtime import SOURCE, extract_method


def test_each_marksman_rechecks_the_locked_lane_before_releasing_arrows(tmp_path):
    source = SOURCE.read_text(encoding="utf-8")
    methods = "\n".join(extract_method(source, signature) for signature in (
        "private boolean launchPairedCrossfireVolley(",
        "private boolean launchMarksmanFan(",
    ))
    java = tmp_path / "VolleyCover.java"
    java.write_text("""
import me.copimine.endevent.domain.Wave7NamedTrialActorPolicy;
import me.copimine.endevent.domain.Wave7NamedTrialActorPolicy.Attack;
class VolleyCover {
    static class LivingEntity {
        boolean exposed;
        LivingEntity getEyeLocation(){return this;}
    }
    static class Player {}
    int arrows, timers;
    Object locked = new Object();
    Object namedTrialAim(LivingEntity actor, Player player){return locked;}
    boolean hasNamedTrialLineOfSight(LivingEntity eye,Object point){
        if(point!=locked)throw new AssertionError("aim drift");
        return eye.exposed;
    }
    boolean launchNamedTrialArrow(LivingEntity a,Player t,Attack attack,float speed,float spread,
                                  boolean glowing,boolean spear){arrows++;return true;}
    void scheduleMarksmanFan(LivingEntity a,Player t,Attack attack,int number,long delay){timers++;}
    public static void main(String[] args) {
        VolleyCover probe = new VolleyCover();
        LivingEntity left = new LivingEntity(), right = new LivingEntity();
        left.exposed = true;
        Player target = new Player();
        int width = Wave7NamedTrialActorPolicy.fanAngles().size();
        if (!probe.launchPairedCrossfireVolley(left,target)
                || probe.launchPairedCrossfireVolley(right,target) || probe.arrows != width)
            throw new AssertionError("each wing needs its own lane");
        if (!probe.launchMarksmanFan(left,target,Attack.MARKSMAN_SPREAD_SHOT,1))
            throw new AssertionError("clear first fan");
        left.exposed = false;
        if (probe.launchMarksmanFan(left,target,Attack.MARKSMAN_SPREAD_SHOT,2)
                || probe.arrows != 2*width || probe.timers != 1)
            throw new AssertionError("new wall must stop the rest of the burst");
    }
""" + methods + "}", encoding="utf-8")
    root = Path(__file__).resolve().parents[1]
    sources = (root / "copimine-end-event/src", root / "tools/minecraft-26.3/protocol/src/main/java")
    subprocess.run(["javac", "-encoding", "UTF-8", "-sourcepath", os.pathsep.join(map(str, sources)),
                    "-d", str(tmp_path), str(java)], check=True, timeout=40)
    subprocess.run(["java", "-cp", str(tmp_path), "VolleyCover"], check=True, timeout=15)
