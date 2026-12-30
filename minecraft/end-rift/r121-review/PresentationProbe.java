package me.copimine.client;
import java.lang.reflect.*;import net.minecraft.world.phys.Vec3;
/** Loads/links official client classes without a window or an OpenGL context; renders no fake footage. */
public final class PresentationProbe{
 public static void main(String[] args)throws Exception{
  for(String c:new String[]{"AbyssalSpecialRenderer","LivingGrip","ArenaSpectacle"}){
   Class.forName("me.copimine.client."+c,false,PresentationProbe.class.getClassLoader()).getDeclaredMethods();
  }
  Class<?> c=Class.forName("me.copimine.client.AbyssalSpecialRenderer");Class<?> sink=Class.forName("me.copimine.client.SealSceneMesh$Sink");int[] count={0};
  var nonLines=new java.util.ArrayList<String>();var walk=StackWalker.getInstance();
  Object s=Proxy.newProxyInstance(sink.getClassLoader(),new Class<?>[]{sink},(p,m,a)->{count[0]++;
   if(walk.walk(st->st.noneMatch(f->f.getClassName().equals("me.copimine.client.AstralVault")&&f.getMethodName().equals("line")))){
    // Keep ordered vertices, colour, light and face flags, not just face count.
    nonLines.add(java.util.Arrays.toString(a));}
   return null;});
  for(String n:new String[]{"drawCrossRibbons","drawImplosionRibbons"}){
   var m=c.getDeclaredMethod(n,sink,Vec3.class,double.class,double.class);m.setAccessible(true);
   for(double age:new double[]{16,38,53,73}){count[0]=0;nonLines.clear();m.invoke(null,s,new Vec3(0,72,0),58.,age);System.out.println(n+":"+age+":"+count[0]);
    var bytes=String.join("\n",nonLines).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    System.out.println("footprint:"+n+":"+age+":"+nonLines.size()+":"+java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes))); }
  }
  if(args.length!=0){
   for(String type:new String[]{"SealSceneCamera","SealVictoryRenderer","Sovereign","SealArenaRevealRenderer","SceneFraming",
     "me.copimine.fabric.event.RiftEffects","me.copimine.fabric.event.AbyssalSpecials","me.copimine.fabric.packmixin.OptionalMinimap"}){
    Class.forName(type.contains(".")?type:"me.copimine.client."+type,false,PresentationProbe.class.getClassLoader()).getDeclaredMethods();}
   var eye=new Vec3(0,75,-14);var body=new Vec3(0,75,0);var sky=new Vec3(-2,122,1);
   var aim=SceneFraming.boundedLook(sky,eye,body);
   if(SceneFraming.referenceLook(body,eye,body,sky,70).distanceTo(sky)>.001||SceneFraming.referenceLook(body,eye,body,sky,150).distanceTo(body)>.001)throw new AssertionError("reference lost overhead insert or return to subject");
   for(int[] cue:new int[][]{{100,42},{280,82},{342,126},{484,220},{744,310},{1080,422},{1296,538},{1366,572}}){
    if(me.copimine.fabric.ScenePace.authored(cue[0])!=cue[1])throw new AssertionError("reference cue "+cue[0]);}
   if(aim.subtract(eye).normalize().dot(body.subtract(eye).normalize())<Math.cos(Math.toRadians(9.1)))throw new AssertionError("director lost subject");
   if(SceneFraming.opacity(eye.lerp(body,.45),.8,eye,body)!=0||SceneFraming.opacity(body.add(0,0,9),.8,eye,body)!=1||SceneFraming.opacity(body.add(8,0,-8),.8,eye,body)!=1)throw new AssertionError("debris clipping scope");
   System.out.println("R121_CLIENT_FRAMING_PASS frontOnly=true subjectAngle<=9.1deg");
   double now=32000000.,x=PresentationTime.delta(now+.25,(long)now,(long)now,false);
   if(x!=.25||PresentationTime.delta(now+.5,(long)now,(long)now,false)!=.5)throw new AssertionError("subframe precision");
   // Late update vs normal adjacent update: identical authoritative timestamp when drawn.
   if(100+PresentationTime.delta(now+5, (long)now,(long)now,false)!=104+PresentationTime.delta(now+5,(long)now+5,(long)now+4,false))throw new AssertionError("phase jump on packet arrival");
   System.out.println("R121_CLIENT_CLOCK_PASS lateFrameNoBackward=true largeWorldSubtick=true");
  }
 }
}
