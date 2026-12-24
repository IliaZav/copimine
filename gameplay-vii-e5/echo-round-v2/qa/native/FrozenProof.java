package me.copimine.fabric.event;
import me.copimine.waves.cycle.EchoRound;
/** Testing-only: no access to mutate the event from wire, packet or command. */
public final class FrozenProof{
 public static EchoRound round(RiftService h){var s=h.state();if(s==null)return null;var e=EchoEnvelope.get(s.waveSeven);return e==null?null:e.round;}
}
