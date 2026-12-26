package me.copimine.ivlight;
/** The revealed, existing jagged ceiling fault widens and gains a local material palette.
 * The active cinematic coordinates, textures and timing remain original. */
public final class RiftPalette {
 private RiftPalette(){}
 public record Pigment(int rgba,boolean luminous){}
 public static double width(double original,double axis,long seed){
  double ph=(seed&255L)*.043;
  return original*(5.8+1.55*Math.sin(axis*12.7+ph)+.72*Math.sin(axis*28.3-1.6)+.28*Math.sin(axis*41.9+ph*.7));
 }
 static int clamp(int x){return Math.clamp(x,0,255);}
 public static Pigment tint(int tile,int argb,boolean luminous){
  int a=argb>>>24,r=(argb>>>16)&255,g=(argb>>>8)&255,b=argb&255;
  if(a==0||(tile!=2&&tile!=3&&tile!=6&&tile!=7))return new Pigment(argb,luminous);
  if(tile==2){
   // Warm magenta-white incandescent inner lip with non-uniform strata preservation.
   int nr=clamp((int)(r*1.12)+148);
   int ng=clamp((int)(g*.96)+112);
   int nb=clamp((int)(b*1.04)+168);
   return new Pigment((a<<24)|(nr<<16)|(ng<<8)|nb,true);
  }
  if(tile==3){
   // Transition rim: luminous lilac-rose with subtle cyan-violet separation.
   if(luminous){
    int nr=clamp((int)(r*1.32)+34);
    int ng=clamp((int)(g*.98)+18);
    int nb=clamp((int)(b*1.36)+42);
    int na=clamp((int)(a*1.25));
    return new Pigment((na<<24)|(nr<<16)|(ng<<8)|nb,true);
   }
   int nr=clamp((int)(r*.94)+18);
   int ng=clamp((int)(g*.88)+14);
   int nb=clamp((int)(b*1.18)+46);
   return new Pigment((a<<24)|(nr<<16)|(ng<<8)|nb,false);
  }
  if(tile==6){
   // Mid outer strata: cooler indigo-violet with faint teal undertone.
   int nr=clamp((int)(r*.86)+12);
   int ng=clamp((int)(g*1.02)+22);
   int nb=clamp((int)(b*1.24)+54);
   return new Pigment((a<<24)|(nr<<16)|(ng<<8)|nb,luminous);
  }
  // Tile 7 (outermost strata): cool teal-indigo framing the warm magenta-white inner lip.
  if(luminous){
   int nr=clamp((int)(r*.92)+12);
   int ng=clamp((int)(g*1.22)+38);
   int nb=clamp((int)(b*1.36)+58);
   int na=clamp((int)(a*1.18));
   return new Pigment((na<<24)|(nr<<16)|(ng<<8)|nb,true);
  }
  int nr=clamp((int)(r*.74)+6);
  int ng=clamp((int)(g*1.08)+26);
  int nb=clamp((int)(b*1.28)+56);
  return new Pigment((a<<24)|(nr<<16)|(ng<<8)|nb,false);
 }
}
