package me.copimine.client.brew;
import net.minecraft.client.Minecraft;import net.minecraft.core.BlockPos;import net.minecraft.client.input.*;import java.util.*;
/** Non-shipping observer of actual server data, clickable panel hitboxes, and native inspect screen. */
public final class EngineerInspector{
 public static boolean allowed(Minecraft m){return BrewEngineerClient.allowed(m);}public static boolean bad(BlockPos p){var n=BrewEngineerClient.at(p);return n!=null&&n.role().equals("chest_bad")&&n.reason().contains("диагонали");}
 public static BlockPos get(String k){var o=BrewEngineerClient.data;return o.has(k)?BlockPos.of(o.get(k).getAsLong()):null;}public static boolean screen(Minecraft m){return m.gui.screen() instanceof EngineerScreen;}
 public static boolean btn(Minecraft m,String text){if(!(m.gui.screen() instanceof EngineerScreen v))return false;for(var b:v.buttons)if(b.text().equals(text)||b.text().startsWith(text)){int xx=b.x()+3,yy=b.y()+6;return v.mouseClicked(new MouseButtonEvent(xx,yy,new MouseButtonInfo(0,0)),false);}return false;}
 public static int draft(){return BrewEngineerClient.draft.size();}public static int rotate(){return BrewEngineerClient.rot;}public static boolean mirrored(){return BrewEngineerClient.mirror;}public static boolean transformsRoundTrip(){for(int r=0;r<4;r++)for(boolean mir:new boolean[]{false,true}){int old=BrewEngineerClient.rot;boolean om=BrewEngineerClient.mirror;BrewEngineerClient.rot=r;BrewEngineerClient.mirror=mir;var p=new BlockPos(-2,3,7);boolean ok=p.equals(BrewEngineerClient.untransform(BrewEngineerClient.transform(p)));BrewEngineerClient.rot=old;BrewEngineerClient.mirror=om;if(!ok)return false;}return true;}
 public static String state(){return BrewEngineerClient.data.toString().length()+" lease="+BrewEngineerClient.lease+" anchor="+BrewEngineerClient.anchor+" nodes="+BrewEngineerClient.nodes.size();}
}
