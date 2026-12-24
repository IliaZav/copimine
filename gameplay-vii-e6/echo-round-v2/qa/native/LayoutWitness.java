package me.copimine.waves.echo;
import me.copimine.fabric.event.RiftService;
/** Test-only. Deliberately has no write method. */
public final class LayoutWitness { public static boolean signed(RiftService h){return EchoLayout.read(h)!=null;} }
