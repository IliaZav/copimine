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
 * The owner texture stays beneath it throughout; each UV texel transitions zombie -> End ink -> transparent, revealing real skin rather than switching materials. */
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
 public static Identifier ink(float age){int tick=Math.clamp((int)age,0,199);var id=Identifier.fromNamespaceAndPath(NS,"runtime/body_"+tick);register(id,new Provider(1,tick));return id;}
 public static Identifier armor(float progress){int tick=Math.clamp(Math.round(progress*24),0,24);var id=Identifier.fromNamespaceAndPath(NS,"runtime/armor_"+tick);register(id,new Provider(2,tick));return id;}
 private static final class Provider implements TextureProvider<TextureContents,TextureResources>{
  final int kind,tick;Provider(int kind,int tick){this.kind=kind;this.tick=tick;}
  public TextureContents prepareState(ResourceManager rm,Identifier id)throws IOException{
   if(kind==0||kind==1){
    try(var source=TextureContents.load(rm,VANILLA)){
     var from=source.image();var out=new NativeImage(64,64,true);
     if(from.getWidth()==64&&from.getHeight()>=32){
      for(int y=0;y<32;y++)for(int x=0;x<64;x++)out.setPixel(x,y,from.getPixel(x,y));
      mirrorLimb(from,out,0,16,16,48);mirrorLimb(from,out,40,16,32,48);
      if(kind==0)return new TextureContents(out,null);
      try(out){return new TextureContents(body(tick,out),null);}
     }out.close();
    }
    return missingState();
   }
   return new TextureContents(armorImage(tick),null);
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
 // The same mapped texel is used for both base and optional clothing layer.
 // No stale black pixels, dyed undershirt or generated replacement skin can remain.
 private static NativeImage body(int t,NativeImage zombie){
  var n=new NativeImage(64,64,true);
  for(int k=0;k<SKIN.length;k+=2){
   int[] r=SKIN[k],outer=SKIN[k+1];float top=k==0?32:r[7];
   for(int y=0;y<r[3];y++)for(int x=0;x<r[2];x++){
    float h=(top-Math.max(0,y-r[5]))/32f;
    float jitter=(float)(3.8*Math.sin((x+k*3)*.65)+2.5*Math.cos((x-y)*.77+k));
    float enter=27+49*h+jitter,leave=enter+47+7*(1-h)+2*(float)Math.sin((x+y+k)*.54);
    int color;
    if(t<enter){color=zombie.getPixel(r[0]+x,r[1]+y);}
    else if(t<leave){
     double dist=Math.min(t-enter,leave-t);int glint=dist<4?12:0;
     int v=13+glint+(int)(5*Math.sin(x*.71+y*.45+t*.19+k));
     boolean fleck=Math.sin(x*.86+y*.57+k*1.4)>.74&&Math.cos(x*.31-y*.93+t*.13)>.26;
     color=fleck?(dist<5?0xff653473:0xff48205c):0xff000000|v<<16|(v-2)<<8|(v+6);
    }else continue;
    if((color>>>24)==0)continue;
    n.setPixel(r[0]+x,r[1]+y,color);n.setPixel(outer[0]+x,outer[1]+y,color);
   }
  }return n;
 }
 private static NativeImage armorImage(int t){var im=new NativeImage(64,32,true);for(int y=0;y<32;y++)for(int x=0;x<64;x++){
  double edge=t/24d*1.35-.16,pattern=.65*(y%16)/15d+.22*Math.sin(x*.40+y*.17)+.13*Math.cos(x*.29-y*.77);
  if(t==0||pattern>edge){int v=20+(int)(6*Math.sin(x*.92+y*.53)+4*Math.cos(x*.38-y*.66));if(pattern-edge<.07)v+=18;im.setPixel(x,y,(x+3*y)%17==0?0xff4b245d:0xff000000|v<<16|(v-2)<<8|(v+5));}
 }return im;}
 private EchoMaterial(){}
}
