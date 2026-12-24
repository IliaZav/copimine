package me.copimine.waves.echoeyes;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import java.nio.file.Path;
import java.io.IOException;
import java.util.*;

/** Runtime textures: read the installed vanilla zombie, no redistributing its pixels.
 * The travelling opaque mask is evaluated in anatomical UV height rather than fading alpha.
 * It remains completely closed while the underlying wide zombie becomes the actual owner. */
public final class EchoMaterial {
 private static final String NS="copimine_wave_echo_eyes";
 private static final Identifier ZOMBIE=Identifier.fromNamespaceAndPath(NS,"runtime/zombie_player");
 private static final Identifier VANILLA=Identifier.withDefaultNamespace("textures/entity/zombie/zombie.png");
 private static TextureManager registered;
 private static final Set<Identifier> registeredIds=new HashSet<>();
 private static void register(Identifier id,Provider p){
  var mgr=Minecraft.getInstance().getTextureManager();
  if(registered!=mgr){registered=mgr;registeredIds.clear();}
  if(registeredIds.add(id))mgr.registerProvider(id,p);
 }
 public static Identifier zombie(){register(ZOMBIE,new Provider(0,0));return ZOMBIE;}
 public static Identifier ink(float age){int tick=Math.clamp((int)age,0,139);var id=Identifier.fromNamespaceAndPath(NS,"runtime/body_"+tick);register(id,new Provider(1,tick));return id;}
 public static Identifier armor(float progress){int tick=Math.clamp(Math.round(progress*24),0,24);var id=Identifier.fromNamespaceAndPath(NS,"runtime/armor_"+tick);register(id,new Provider(2,tick));return id;}
 private static final class Provider implements TextureProvider<TextureContents,TextureResources>{
  final int kind,tick;Provider(int kind,int tick){this.kind=kind;this.tick=tick;}
  public TextureContents prepareState(ResourceManager rm,Identifier id)throws IOException{
   if(kind==0){
    try(var source=TextureContents.load(rm,VANILLA)){
     var from=source.image();var out=new NativeImage(64,64,true);
     if(from.getWidth()==64&&from.getHeight()>=32){
      for(int y=0;y<32;y++)for(int x=0;x<64;x++)out.setPixel(x,y,from.getPixel(x,y));
      mirrorLimb(from,out,0,16,16,48);mirrorLimb(from,out,40,16,32,48);
      return new TextureContents(out,null);
     }out.close();
    }
    return missingState();
   }
   return new TextureContents(kind==1?body(tick):armorImage(tick),null);
  }
  public TextureContents missingState(){var n=new NativeImage(64,64,true);n.fillRect(0,0,64,64,0xff22212a);return new TextureContents(n,null);}
  public TextureResources createTexture(TextureContents state,Identifier id){try(state){return TextureResources.from2dImage(id::toString,state.image());}}
  public void dumpContents(Identifier id,Path dir,TextureResources t){t.dumpContents(id,dir);}
  public void releaseTexture(TextureResources t){t.close();}
 }
 private static void mirrorLimb(NativeImage s,NativeImage d,int sx,int sy,int dx,int dy){
  // Box UV: top/bottom and front/back reflected; side faces exchanged, preserving seam polarity.
  int[][] faces={{4,0,4,4,4},{8,0,4,4,8},{0,4,4,12,8},{4,4,4,12,4},{8,4,4,12,0},{12,4,4,12,12}};
  for(int[] f:faces)for(int y=0;y<f[3];y++)for(int x=0;x<f[2];x++)d.setPixel(dx+f[0]+x,dy+f[1]+y,s.getPixel(sx+f[4]+f[2]-1-x,sy+f[1]+y));
 }
 // UV rectangle, height above soles at its upper edge, cube width/depth/height.
 private static final int[][] SKIN={{0,0,32,16,8,8,8,8},{32,0,32,16,8,8,8,8},
  {16,16,24,16,8,4,12,24},{16,32,24,16,8,4,12,24},
  {40,16,16,16,4,4,12,24},{40,32,16,16,4,4,12,24},
  {32,48,16,16,4,4,12,24},{48,48,16,16,4,4,12,24},
  {0,16,16,16,4,4,12,12},{0,32,16,16,4,4,12,12},
  {16,48,16,16,4,4,12,12},{0,48,16,16,4,4,12,12}};
 private static NativeImage body(int t){
  var n=new NativeImage(64,64,true);
  for(int k=0;k<SKIN.length;k++){
   int[] r=SKIN[k];float top=k<2?32:r[7];
   for(int y=0;y<r[3];y++)for(int x=0;x<r[2];x++){
    float h=(top-Math.max(0,y-r[5]))/32f;
    if(k==2||k==3)h=(24-Math.max(0,y-4))/32f;
    float wave=.044f*(float)Math.sin((x+k*3)*.65f)+.031f*(float)Math.cos((x-y)*.87f+k);
    float edge=t<62?-0.14f+1.30f*EchoPersonalLook.ease(t,21,58):1.16f-1.30f*EchoPersonalLook.ease(t,65,99);
    float d=edge-h+wave;if(d<0)continue;
    int ripple=5+(int)(4*Math.sin(x*.71+y*.45+t*.19+k));
    int gloss=d<.075?23+(int)(6*Math.cos(x*.57+t*.17)):ripple+((x+3*y+k)%13==0?11:0);
    int v=13+gloss;n.setPixel(r[0]+x,r[1]+y,0xff000000|v<<16|(v-2)<<8|(v+5));
   }
  }return n;
 }
 private static NativeImage armorImage(int t){var im=new NativeImage(64,32,true);for(int y=0;y<32;y++)for(int x=0;x<64;x++){
  double edge=t/24d*1.35-.16,pattern=.65*(y%16)/15d+.22*Math.sin(x*.40+y*.17)+.13*Math.cos(x*.29-y*.77);
  if(t==0||pattern>edge){int v=20+(int)(6*Math.sin(x*.92+y*.53)+4*Math.cos(x*.38-y*.66));if(pattern-edge<.07)v+=18;im.setPixel(x,y,0xff000000|v<<16|(v-2)<<8|(v+5));}
 }return im;}
 private EchoMaterial(){}
}
