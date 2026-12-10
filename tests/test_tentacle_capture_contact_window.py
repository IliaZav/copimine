"""The committed grab contact must land through the tentacle's own i-frames.

The same Kagune almost always lands an ordinary small strike a moment before the
grab resolves, so the capture contact hit arrives inside that strike's i-frame
window. Vanilla swallows or halves such a hit; the capture then refuses itself
with zero final damage and falls into MISS_RECOVERY, which is what the live run
showed. The contact is a committed event like the throw, so it must clear the
window exactly once and restore it when protection denies the hit.
"""
from pathlib import Path
import subprocess
from tests.test_boss_phase_damage_transaction_adapter import _method

ROOT = Path(__file__).resolve().parents[1]


def test_committed_capture_contact_lands_through_a_small_strike_window(tmp_path):
    source = (ROOT / "copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java").read_text(encoding="utf-8")
    methods = _method(source, "private boolean applyTentacleReleaseHit(")
    methods += "\n" + _method(source, "private String tentacleReleaseRefusal(")
    methods += "\n    private String bossActorDamageRefusal(LivingEntity b, LivingEntity a, Player p) { return \"stub\"; }"
    probe = tmp_path / "CaptureContactProbe.java"
    probe.write_text(r'''
import java.util.*;
import java.util.logging.Logger;
import me.copimine.endevent.domain.TentacleThrowPolicy;

public class CaptureContactProbe {
    enum EntityEffect { HURT }
    record Vector(double x,double y,double z) { }
    static class Location { double getX(){return 1;} double getY(){return 64;} double getZ(){return 2;}
        Location add(double x,double y,double z){return this;} }
    static class World { UUID getUID(){return UUID.fromString("00000000-0000-0000-0000-000000000001");} }
    static final World WORLD=new World();
    static class Entity {
        final UUID id=UUID.randomUUID(); boolean valid=true,dead=false,owned=true;
        UUID getUniqueId(){return id;} World getWorld(){return WORLD;}
        Location getLocation(){return new Location();}
        boolean isValid(){return valid;} boolean isDead(){return dead;}
    }
    static class ItemDisplay extends Entity { }
    static class LivingEntity extends Entity { }
    static class Player extends LivingEntity {
        // Strict model of a full i-frame window: a hit is swallowed, not halved,
        // so the difference between clearing and not clearing is observable.
        double hp=20; int events,hurts;
        int noDamageTicks,maxNoDamageTicks=20;
        boolean isOnline(){return true;} boolean isInvulnerable(){return false;}
        double getHealth(){return hp;} void setHealth(double value){hp=value;}
        int getNoDamageTicks(){return noDamageTicks;}
        int getMaximumNoDamageTicks(){return maxNoDamageTicks;}
        void setNoDamageTicks(int ticks){noDamageTicks=ticks;}
        void damage(double amount,Entity source){
            if (!(source instanceof LivingEntity)) throw new AssertionError("contact needs a living carrier");
            events++; if (noDamageTicks > maxNoDamageTicks/2) return; hp-=amount; noDamageTicks=maxNoDamageTicks;
        }
        void playEffect(EntityEffect effect){hurts++;}
    }
    final String eventId="event-7"; final long generation=9;
    final Map<UUID,UUID> tentacleHitboxesByDisplay=new HashMap<>();
    final Map<UUID,Entity> ownedEntities=new HashMap<>();
    boolean ownedBySession(Entity e,String event,long gen){return e.owned;}
    final LivingEntity bossActor=new LivingEntity();
    LivingEntity liveBoss(){return bossActor;}
    boolean applyBossActorAbilityDamage(LivingEntity boss,LivingEntity source,Player player,double amount){
        double before=player.getHealth(); player.damage(amount,source); return player.getHealth()<before;
    }
    Logger getLogger(){return Logger.getLogger("capture-contact");}
''' + methods + r'''
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        var p=new CaptureContactProbe(); var d=new ItemDisplay(); var carrier=new LivingEntity();
        p.ownedEntities.put(d.id,d); p.ownedEntities.put(carrier.id,carrier);
        p.tentacleHitboxesByDisplay.put(d.id,carrier.id);

        var plain=new Player(); plain.noDamageTicks=20;
        check(!p.applyTentacleReleaseHit(d,plain,false),
                "an uncommitted hit must still lose to the i-frame window");
        check(plain.hp==20 && plain.noDamageTicks==20,
                "an uncommitted refusal must not clear the window it could not use");

        var cleared=new Player(); cleared.noDamageTicks=20;
        check(p.applyTentacleReleaseHit(d,cleared,true),"the committed contact must land through i-frames");
        check(cleared.hp==10 && cleared.hurts==1,"the committed contact applied no damage");

        var denied=new Player(); denied.noDamageTicks=17; denied.hurts=0;
        p.ownedEntities.remove(carrier.id);
        check(!p.applyTentacleReleaseHit(d,denied,true),"a missing carrier must refuse the contact");
        check(denied.noDamageTicks==17,"a denied committed contact must restore the window it cleared");

        var fresh=new Player();
        check(p.applyTentacleReleaseHit(d,new Player(),true)==false,"carrier removal must stay the cause");
        check(fresh.noDamageTicks==0,"a target already outside its window is never touched");
    }
}
''', encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", "-sourcepath", str(ROOT / "copimine-end-event/src"),
                             "-d", str(tmp_path), str(probe)], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
    result = subprocess.run(["java", "-cp", str(tmp_path), "CaptureContactProbe"], capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
