package me.copimine.client;
import java.lang.ref.WeakReference;
import java.util.UUID;
import me.copimine.fabric.admin.AdminHubWire;
import net.minecraft.client.Minecraft;

/** UI navigation only: incoming authorised server roster decides whether a target is present. */
public final class ReviewCardRoute {
    private static WeakReference<ControlDesk> waiting=new WeakReference<>(null);
    private static UUID requested; private static long since;
    private final ControlDesk origin; private final Object connection; private final String target;
    private ReviewCardRoute(ControlDesk d,Object connection,String target){origin=d;this.connection=connection;this.target=target;}
    public String uuid(){return target;}
    public static String chosen(ReviewCardRoute route){return route==null?"":route.target;}
    public static void request(ControlDesk d,UUID id){
        var m=Minecraft.getInstance();
        if(id==null||m.gui==null||m.gui.screen()!=d||!d.operator()||m.getConnection()==null)return;
        waiting=new WeakReference<>(d);requested=id;since=System.nanoTime();
        // Keep the existing screen visible unless/until the authorised server opens the new one.
        m.getConnection().sendCommand("cmhub players");
    }
    public static ReviewCardRoute receive(AdminHubWire.SyncFrame f){
        var m=Minecraft.getInstance();var d=waiting.get();var id=requested;
        waiting.clear();requested=null;
        if(d==null||id==null||m.gui==null||m.gui.screen()!=d||m.getConnection()==null||!d.operator()||
          f.openTab()!=1||System.nanoTime()-since>10_000_000_000L)return null;
        String u=id.toString();for(var p:f.players())if(u.equals(p.uuid()))return new ReviewCardRoute(d,m.getConnection(),u);
        return null;
    }
    public boolean matches(String u){var m=Minecraft.getInstance();return target.equals(u)&&m.getConnection()==connection&&origin.operator();}
    public Runnable economy(){return ()->{if(!matches(target))return;var m=Minecraft.getInstance();m.gui.setScreen(origin);origin.tab=2;origin.load(true);};}
    public Runnable moderation(){return ()->{if(!matches(target))return;var m=Minecraft.getInstance();m.gui.setScreen(origin);origin.go(3);};}
}
