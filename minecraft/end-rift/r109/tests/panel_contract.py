"""Exercise the actual two screens with in-memory drawing and transport doubles. No game bootstrap."""
from pathlib import Path
import os,tempfile,re,subprocess
root=Path(__file__).resolve().parents[1]
src="\n".join(next((root/"client").rglob(c+".java")).read_text(encoding="utf-8") for c in ["WorkshopScreen","AdminHubScreen","BuilderScreen"])
src=re.sub(r"(?m)^(package|import) .*;$","",src).replace("public abstract class","abstract class").replace("public final class","final class").replace("net.minecraft.client.Minecraft","Minecraft")
wire=(root/"src/me/copimine/fabric/admin/AdminHubWire.java").read_text(encoding="utf8")
frames="".join(re.search("public record "+name+r"\([^)]*\)",wire,re.S).group()+"{}" for name in ["PlayerRow","AppealRow","SyncFrame","ConfirmDimension"])
items=",".join(i+"=new Item()" for i in sorted(set(re.findall(r"Items\.([A-Z_]+)",src))))
doubles="""
import java.util.*;
import java.util.function.*;
class Item {}
record ItemStack(Item item){}
record MouseButtonEvent(int x,int y){boolean isLeftMouse(){return true;}}
record KeyEvent(int key){}
class Component {static String literal(String s){return s;}}
class EditBox {
 EditBox(Font f,int x,int y,int w,int h,String s){}
 void setHint(String s){} void setValue(String s){} void setMaxLength(int l){}
 void setFocused(boolean b){} void setVisible(boolean b){} boolean isFocused(){return false;}
 void setResponder(Consumer<String> c){}
}
record BlockPos(int getX,int getY,int getZ){String toShortString(){return getX+", "+getY+", "+getZ;}}
record SelectionFrame(String dimension,BlockPos a,BlockPos b){}
record EditorFrame(SelectionFrame selection,boolean wand,List<String> names,List<Box> boxes){
 record Box(String dimension,int minX,int minY,int minZ,int maxX,int maxY,int maxZ,int color){}
}
class Font {
 int width(String s){return 6*s.length();}
 String plainSubstrByWidth(String s,int n){return s.substring(0,Math.min(s.length(),n/6));}
}
class Minecraft {
 static final Minecraft mc=new Minecraft();
 static Minecraft getInstance(){return mc;}
 Minecraft player=this;
 BlockPos blockPosition(){return new BlockPos(10,65,20);}
 Minecraft getConnection(){return mc;}
 void sendCommand(String s){AdminHubClient.sent.add(s);}
}
class AdminHubClient{
 static List<String> sent=new ArrayList<>();
 static void requestRefresh(int tab){}
 static void sendAction(String... args){sent.add(String.join("|",args));}
}
class Screen {
 Minecraft minecraft=Minecraft.mc; Font font=new Font();int width,height;
 Screen(String s){} protected void init(){} void clearWidgets(){} void addRenderableWidget(EditBox e){}
 void tick(){}void onClose(){}boolean isPauseScreen(){return false;}
 void extractRenderState(GuiGraphicsExtractor g){}
 boolean mouseClicked(MouseButtonEvent e,boolean twice){return false;}
 boolean mouseScrolled(double a,double b,double sx,double sy){return false;}
 boolean keyPressed(KeyEvent e){return false;}
}
class GuiGraphicsExtractor{
 int w,h; Map<String,MouseButtonEvent> words=new HashMap<>();
 int mouseX(){return -1;}int mouseY(){return -1;}
 void check(int a,int b,int x,int y){if(a<0||b<0||x>w||y>h||x<a||y<b)throw new AssertionError("bounds "+a+" "+b+" "+x+" "+y);}
 void text(Font f,String s,int x,int y,int c){check(x,y,x+f.width(s),y+9);words.put(s,new MouseButtonEvent(x+1,y+1));}
 void fill(int a,int b,int x,int y,int c){check(a,b,x,y);}
 void outline(int a,int b,int x,int y,int c){check(a,b,a+x,b+y);}
 void item(ItemStack i,int a,int b){check(a,b,a+16,b+16);}
}
"""
trial="""
class Trial {
 static GuiGraphicsExtractor g=new GuiGraphicsExtractor();
 static void draw(WorkshopScreen s){g.words.clear();s.extractRenderState(g);}
 static void size(WorkshopScreen s,int w,int h){g.w=s.width=w;g.h=s.height=h;s.init();draw(s);}
 static void click(WorkshopScreen s,String label){
  draw(s);var e=g.words.get(label);
  if(e==null||!s.mouseClicked(e,false))throw new AssertionError(label+" "+g.words.keySet());
  draw(s);
 }
 static AdminHubWire.SyncFrame state(int tab,boolean online){
  var p=new AdminHubWire.PlayerRow("Tester","uuid",20,20,20,25,"survival","overworld",10,70,-20,false,false,false,false,false,0,true);
  return new AdminHubWire.SyncFrame(tab,20,2,100,256,1,100,1,0,"normal",0,false,false,true,false,5000,false,true,true,true,true,true,true,false,"RECOVERY_REQUIRED",1,0,0,0,0,0,"",online?List.of(p):List.of(),List.of(),List.of(),List.of("Tester|uuid"),List.of());
 }
 public static void main(String[] args){
  var sent=AdminHubClient.sent;
  for(int w:new int[]{320,427,512,854,1366}){
   int h=Math.max(240,w*9/16);
   var a=new AdminHubScreen(state(0,true));size(a,w,h);
   for(int i=0;i<8;i++){draw(a);a.navigate(1);}
   click(a,"Доступ");click(a,"Tester   ·   убрать");click(a,"Отмена");assert sent.isEmpty();
   click(a,"Tester   ·   убрать");click(a,"Подтвердить");assert sent.removeFirst().equals("allow_remove||Tester|uuid");
   a.navigate(-1);draw(a);click(a,"Tester   ·   25 мс");click(a,"Лечить");
   assert sent.removeFirst().equals("heal|Tester#uuid||");
   click(a,"Режимы");click(a,"Творчество");click(a,"Отмена");assert sent.isEmpty();
   click(a,"Творчество");click(a,"Подтвердить");assert sent.removeFirst().equals("gamemode|Tester#uuid|creative|");
   click(a,"Санкции");click(a,"Заморозить");a.applySync(state(-1,false));draw(a);
   assert sent.isEmpty()&&!g.words.containsKey("Подтвердить");
   var frame=new EditorFrame(new SelectionFrame("overworld",new BlockPos(-5,71,40),new BlockPos(3,76,15)),false,List.of("GATE.test:0","ENTRY.test:1"),List.of());
   var b=new BuilderScreen(frame);size(b,w,h);
   for(int i=0;i<7;i++){draw(b);b.navigate(1);}
   click(b,"Ворота · test");click(b,"Закрыть ворота");assert sent.isEmpty();click(b,"Подтвердить");
   assert sent.equals(List.of("cmdungeon gate close test","cmdungeon editor"));sent.clear();
   b.navigate(1);draw(b);b.navigate(1);draw(b);b.navigate(1);
   b.navigate(-1);draw(b);click(b,"Проверить ядро");assert sent.removeFirst().equals("ev_cmd||core status|");
   b.navigate(1);draw(b);
   assert BuilderScreen.size(frame.selection().a(),frame.selection().b()).equals("9 × 6 × 26");
  }
  System.out.println("PANELS PASS widths=5 tabs=8+7 confirm/cancel/disconnect/gate/UUID/geometry clientLaunched=false");
 }
}
"""
with tempfile.TemporaryDirectory() as tmp:
    f=Path(tmp)/"Trial.java"
    f.write_text(doubles+"class Items {static Item "+items+";} class AdminHubWire {"+frames+"}\n"+src+trial,encoding="utf8")
    subprocess.run(["javac","-encoding","UTF-8","--release","25",f],check=True)
    subprocess.run(["java","-ea","-cp",tmp,"Trial"],check=True)
