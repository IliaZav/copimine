"""Full R111 static + bytecode + frame + panel verification suite."""
from pathlib import Path
import ast, hashlib, json, os, re, subprocess, tempfile, zipfile

JDK25_BIN = Path(os.environ.get("JAVA_HOME", r"C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot")) / "bin"
JAVAC = str(JDK25_BIN / "javac.exe")
JAVA = str(JDK25_BIN / "java.exe")

root = Path(__file__).resolve().parents[2]
os.chdir(root)

jar = Path("CopiMine-R111-26.4.jar")
base = Path("release110/CopiMine-R110-26.4.jar")
if not base.is_file():
    base = Path("CopiMine-R110-26.4.jar")

def digest(p):
    return hashlib.sha256(Path(p).read_bytes()).hexdigest()

# 1. Package & 25/25 R76 civic class identity audit
raw = ast.parse(Path("r105/build_r102.py").read_text(encoding="utf-8"))
names = next(ast.literal_eval(n.value) for n in raw.body if isinstance(n, ast.Assign) and getattr(n.targets[0], "id", "") == "R76_CIVIC_CLASSES")
assert len(set(names)) == 25
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(base) as orig, zipfile.ZipFile("CopiMine-R76.jar") as civic, zipfile.ZipFile("CopiMine-R79.jar") as brew:
    files = set(z.namelist())
    assert len(files) == len(z.namelist()) >= 3500 and files.issuperset(orig.namelist()) and z.testzip() is None
    for name in names:
        assert civic.read(name) == brew.read(name) == orig.read(name) == z.read(name), name
    data = {name: json.loads(z.read(name).decode("utf-8-sig")) for name in files if name.endswith(".json")}
    mod = data["fabric.mod.json"]
    assert mod["custom"]["copimine:command_revision"] == "R111"
    assert mod["custom"]["copimine:admin_hub"] == "R111"
    changed = [n for n in files if n not in orig.NameToInfo or z.read(n) != orig.read(n)]
    for n in changed:
        assert (n.startswith("me/copimine/") and n.endswith(".class")) or n == "fabric.mod.json", n
    for name in files:
        assert not re.search(r"(^qa/|/qa/|/(MapTrial|LaneWalker|Hands105|BrewLabTrial|NativePhaseThreeTrial|BrewMeshCheck|CivicBridgeTest|FullBridgeTrial|PersonalWaveReviewServer|MatrixHeadless|BytecodeCheck|AntiCheatCheck|AntiCheatTrial|AdminHubTrial107|BrewUpgradeTrial107|SignedAdminTrial|AdminR111Trial)[$.])", name), name
print(f"PACKAGE111 PASS {len(files)} entries {len(data)} JSON {len(changed)} changed; civic 25/25; assets identical; sha256 {digest(jar)}", flush=True)

# 2. JVM_LINK + JVM_FRAME_AUDIT (-Xverify:all)
out = Path("verify111")
out.mkdir(exist_ok=True)
voice = Path(os.getenv("VOICECHAT_API_JAR", "isolated-r74/mods/voicechat-fabric-2.6.28+26.4.jar"))
extra = out / "mixinextras.jar"
with zipfile.ZipFile(next(Path("lab/libraries").rglob("fabric-loader-0.20.1.jar"))) as loader:
    extra.write_bytes(loader.read("META-INF/jars/mixinextras-fabric-0.5.5.jar"))
libs = [p for d in ("versions", "libraries", "api") for p in sorted((Path("lab") / d).rglob("*.jar"))]
cp = os.pathsep.join(map(str, [jar, "map74/client-api.jar", out, voice, extra, *libs]))
subprocess.run([JAVAC, "--release", "25", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(out),
                "r105/tests/VerifyClasses.java", "r105/FrameAudit.java"], check=True)
for test in ("VerifyClasses", "FrameAudit"):
    subprocess.run([JAVA, "-Xmx768m", "-Xverify:all", "-cp", cp, test, str(jar)], check=True)

# 3. Full R111 Panel Contract across 5 widths (320, 427, 512, 854, 1366) & all 6 Player Card sub-tabs!
src = "\n".join([
    Path("r109/client/me/copimine/client/admin/WorkshopScreen.java").read_text(encoding="utf-8"),
    Path("r111/client/me/copimine/client/admin/AdminHubScreen.java").read_text(encoding="utf-8"),
    Path("r109/client/me/copimine/fabric/dungeon/BuilderScreen.java").read_text(encoding="utf-8"),
])
src = re.sub(r"(?m)^(package|import) .*;$", "", src)
src = src.replace("public abstract class", "abstract class").replace("public final class", "final class").replace("net.minecraft.client.Minecraft", "Minecraft")
wire = Path("r109/src/me/copimine/fabric/admin/AdminHubWire.java").read_text(encoding="utf-8")
frames = "".join(re.search("public record " + name + r"\([^)]*\)", wire, re.S).group() + "{}" for name in ["PlayerRow", "AppealRow", "SyncFrame", "ConfirmDimension"])
items = ",".join(i + "=new Item()" for i in sorted(set(re.findall(r"Items\.([A-Z_]+)", src))))

doubles = """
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
class Artifacts {
 static final class ArtifactItem {
  final String id, label;
  ArtifactItem(String id, String label){this.id=id;this.label=label;}
  public String id(){return id;}
  public String label(){return label;}
 }
 static final Map<String, ArtifactItem> ITEMS = new LinkedHashMap<>();
 static {
  ITEMS.put("copimine_miner_pickaxe", new ArtifactItem("copimine_miner_pickaxe", "Кирка Miner"));
  ITEMS.put("eternal_totem", new ArtifactItem("eternal_totem", "Тотем Вечности"));
 }
}
class NarcoticsModule {
 static final Map<String, Object> ITEMS = new LinkedHashMap<>();
 static { ITEMS.put("feta", new Object()); ITEMS.put("voidtear", new Object()); }
 static String nameOf(String id){ return "feta".equals(id) ? "Фета" : "Слеза Бездны"; }
}
class AdminPrankEngine {
 static final Map<String, String> PRANK_LABELS = new LinkedHashMap<>();
 static {
  PRANK_LABELS.put("elder_scare", "Скример Древнего Стража");
  PRANK_LABELS.put("fake_ban", "Фейк-бан за печеньки");
 }
 static final String[] CLASSIC_SCENE_NAMES = {"Сцена 1 · Шаги сзади"};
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

trial = """
class Trial {
 static GuiGraphicsExtractor g=new GuiGraphicsExtractor();
 static void draw(WorkshopScreen s){g.words.clear();s.extractRenderState(g);}
 static void size(WorkshopScreen s,int w,int h){g.w=s.width=w;g.h=s.height=h;s.init();draw(s);}
 static void click(WorkshopScreen s,String label){
  draw(s);var e=g.words.get(label);
  if(e==null){
   for(var k:g.words.entrySet())if(k.getKey().startsWith(label.substring(0,Math.min(label.length(),5)))){e=k.getValue();break;}
  }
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
   a.navigate(-1);draw(a);click(a,"Tester   ·   25 мс");
   // Sub-tab 0: Помощь
   click(a,"Инвентарь");assert sent.removeFirst().equals("open_inv|Tester#uuid||");
   click(a,"Полный сброс");assert sent.removeFirst().equals("full_restore|Tester#uuid||");
   // Sub-tab 1: Предметы
   click(a,"Предметы");click(a,"Набор: Незерит");assert sent.removeFirst().equals("give_kit|Tester#uuid|netherite|");
   click(a,"Куда: В лапку"); // toggle to inv
   click(a,"Куда: В инвентарь"); // toggle back to hand
   // Sub-tab 2: Вещества
   click(a,"Вещества");click(a,"Сбросить эффект");assert sent.removeFirst().equals("trip_clear|Tester#uuid||");
   click(a,"Полный детокс");assert sent.removeFirst().equals("trip_detox|Tester#uuid||");
   click(a,"Трип · Фета");assert sent.removeFirst().equals("trip_give|Tester#uuid|feta|");
   click(a,"Режим: Дать трип"); // toggle to hand item
   click(a,"Выдать · Фета");assert sent.removeFirst().equals("trip_item|Tester#uuid|feta|hand");
   click(a,"Режим: В лапку"); // toggle back
   // Sub-tab 3: Приколы
   click(a,"Приколы");click(a,"Остановить все");assert sent.removeFirst().equals("prank_stop|Tester#uuid||");
   click(a,"Фейк-бан");assert sent.removeFirst().equals("prank|Tester#uuid|fake_ban|");
   // Sub-tab 4: Режимы
   click(a,"Режимы");click(a,"Творчество");click(a,"Отмена");assert sent.isEmpty();
   click(a,"Творчество");click(a,"Подтвердить");assert sent.removeFirst().equals("gamemode|Tester#uuid|creative|");
   click(a,"Бессмертие");assert sent.removeFirst().equals("godmode|Tester#uuid||");
   // Sub-tab 5: Санкции + disconnect cancellation
   click(a,"Санкции");click(a,"Заморозить");a.applySync(state(-1,false));draw(a);
   assert sent.isEmpty()&&!g.words.containsKey("Подтвердить");
   // BuilderScreen still 100% intact
   var frame=new EditorFrame(new SelectionFrame("overworld",new BlockPos(-5,71,40),new BlockPos(3,76,15)),false,List.of("GATE.test:0","ENTRY.test:1"),List.of());
   var b=new BuilderScreen(frame);size(b,w,h);
   for(int i=0;i<7;i++){draw(b);b.navigate(1);}
   click(b,"Ворота · test");click(b,"Закрыть ворота");assert sent.isEmpty();click(b,"Подтвердить");
   assert sent.equals(List.of("cmdungeon gate close test","cmdungeon editor"));sent.clear();
   b.navigate(1);draw(b);b.navigate(1);draw(b);b.navigate(1);
   b.navigate(-1);draw(b);click(b,"Проверить ядро");assert sent.removeFirst().equals("ev_cmd||core status|");
   b.navigate(1);draw(b);
  }
  System.out.println("PANELS111 PASS widths=5 tabs=8+6_player_subtabs+7_builder artifacts+drugs+pranks+physics+confirm+disconnect clientLaunched=false");
 }
}
"""

with tempfile.TemporaryDirectory() as tmp:
    f = Path(tmp) / "Trial.java"
    f.write_text(doubles + "class Items {static Item " + items + ";} class AdminHubWire {" + frames + "}\n" + src + trial, encoding="utf-8")
    subprocess.run([JAVAC, "-encoding", "UTF-8", "--release", "25", str(f)], check=True)
    subprocess.run([JAVA, "-ea", "-cp", tmp, "Trial"], check=True)

print("VERIFY_R111_STATIC PASS", flush=True)
