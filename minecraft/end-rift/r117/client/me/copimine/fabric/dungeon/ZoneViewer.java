package me.copimine.fabric.dungeon;
import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
/** Read-only orthographic isometric viewer of actual bounded server block samples and exact layers.
 * Camera motion is local arithmetic; never sends movement, game-mode or world edit packets. */
final class ZoneViewer {
 private record V(double x,double y,double z){}
 private record P(double x,double y,double depth){}
 private record Face(P[] points,int color,double depth){}
 private final List<Face> faces=new ArrayList<>();private Set<Long> occupied=Set.of();private StudioFrame.Inspect occupiedSource;private boolean miniature;
 private String key="";
 private double yaw=.65,pitch=.42,zoom=1,tx,ty,tz;
 private int slice=Integer.MAX_VALUE;
 private boolean rotate=true,showBlocks=true;
 private long last=System.nanoTime();
 private int x,y,w,h;private double scale,cx,cy,cz,span=1;
 private PolygonZones.Group shape;
 void reset(){yaw=.65;pitch=.42;zoom=1;tx=ty=tz=0;slice=Integer.MAX_VALUE;rotate=true;showBlocks=true;last=System.nanoTime();}
 void rotation(){rotate=!rotate;}
 boolean rotating(){return rotate;}
 boolean blocks(){return showBlocks;}
 void toggleBlocks(){showBlocks=!showBlocks;}
 int slice(){return slice;}
 void slice(int step){if(shape==null)return;var b=shape.bounds();if(slice==Integer.MAX_VALUE)slice=b.maxY();slice=Math.clamp(slice+step,b.minY()-1,b.maxY());if(slice>=b.maxY())slice=Integer.MAX_VALUE;}
 void speed(double dx,double dy,boolean pan){rotate=false;if(pan){tx-=dx/Math.max(.1,scale)*Math.cos(yaw);tz+=dx/Math.max(.1,scale)*Math.sin(yaw);ty+=dy/Math.max(.1,scale);}else{yaw+=dx*.012;pitch=Math.clamp(pitch+dy*.012,-1.45,1.45);}clamp();}
 void wheel(double d){zoom=Math.clamp(zoom*Math.pow(1.15,d),.4,8);rotate=false;}
 void move(int forward,int right,int vertical){rotate=false;double s=Math.max(.35,span*.05)/zoom;tx+=(Math.sin(yaw)*forward+Math.cos(yaw)*right)*s;tz+=(Math.cos(yaw)*forward-Math.sin(yaw)*right)*s;ty+=vertical*s;clamp();}
 void focus(StudioFrame.InspectMark a){if(shape==null)return;tx=a.x()+.5-cx;ty=a.y()+.5-cy;tz=a.z()+.5-cz;zoom=2.2;rotate=false;clamp();}
 private void clamp(){double lim=Math.max(2,span*.9);tx=Math.clamp(tx,-lim,lim);ty=Math.clamp(ty,-lim,lim);tz=Math.clamp(tz,-lim,lim);}
 boolean inside(double px,double py){return px>=x&&px<x+w&&py>=y&&py<y+h;}
 void draw(GuiGraphicsExtractor g,Font font,int x,int y,int w,int h,PolygonZones.Group group,StudioFrame.Inspect inspect,boolean small){
   if(group==null||w<20||h<20)return;
   this.x=x;this.y=y;this.w=w;this.h=h;this.shape=group;this.miniature=small;
   me.copimine.dungeon.domain.Cuboid b;
   try{b=group.bounds();}catch(IllegalArgumentException ex){
      var fs=group.layers().stream().flatMap(l->l.flags().stream()).toList();if(fs.isEmpty()){g.fill(x,y,x+w,y+h,0xff181f1c);g.text(font,"Поставьте первый флажок",x+8,y+8,0xffc7b89d);return;}
      int X=fs.stream().mapToInt(PolygonZones.Flag::x).min().orElse(0),XX=fs.stream().mapToInt(PolygonZones.Flag::x).max().orElse(0),Z=fs.stream().mapToInt(PolygonZones.Flag::z).min().orElse(0),ZZ=fs.stream().mapToInt(PolygonZones.Flag::z).max().orElse(0);
      int Y=fs.stream().mapToInt(PolygonZones.Flag::y).min().orElse(0),YY=fs.stream().mapToInt(PolygonZones.Flag::y).max().orElse(0);for(var l:group.layers()){if(l.low()!=null)Y=Math.min(Y,l.low());if(l.high()!=null)YY=Math.max(YY,l.high());}
      if((long)XX-X>256||(long)ZZ-Z>256||(long)YY-Y>256){g.fill(x,y,x+w,y+h,0xff181f1c);g.text(font,"Контур превышает размер",x+8,y+8,0xffd5a284);return;}b=new me.copimine.dungeon.domain.Cuboid(X,Y,Z,XX,YY,ZZ);
   }String id=(inspect==null?"draft/":inspect.key())+group.name();
   if(!id.equals(key)){key=id;reset();}
   boolean rect=inspect!=null&&"preview_rect".equals(group.name())&&!inspect.key().contains(".poly_");double centerOffset=rect?.5:0,cornerOffset=rect?0:.5;
    cx=(b.minX()+b.maxX()+1)/2d-centerOffset;cy=(b.minY()+b.maxY()+1)/2d;cz=(b.minZ()+b.maxZ()+1)/2d-centerOffset;span=Math.max(1,Math.max(b.sizeY(),Math.max(b.sizeX()-(rect?1:0),b.sizeZ()-(rect?1:0))));
   long now=System.nanoTime();double dt=Math.clamp((now-last)/1e9,0,.1);last=now;if(rotate)yaw+=dt*.32;
   scale=Math.min(w-18,h-18)/(span*1.72+1)*zoom;
   g.fill(x,y,x+w,y+h,0xff151e1c);g.enableScissor(x+1,y+1,x+w-1,y+h-1);
   if(inspect!=null&&showBlocks){if(occupiedSource!=inspect){occupiedSource=inspect;var set=new HashSet<Long>();for(var a:inspect.blocks())set.add(net.minecraft.core.BlockPos.asLong(a.x(),a.y(),a.z()));occupied=Set.copyOf(set);}faces.clear();for(var a:inspect.blocks())if(a.y()<=slice)cube(a);
     faces.sort(Comparator.comparingDouble(Face::depth));for(var f:faces)fill(g,f.points,f.color);}
   int k=0;for(var layer:group.layers()){
      int ink=0xff000000|PolygonZones.color(group.color());if(k++>0)ink=shade(ink,.84);
      if(layer.flags().isEmpty()||layer.low()!=null&&layer.low()>slice)continue;double lo=layer.low()==null?layer.flags().stream().mapToInt(PolygonZones.Flag::y).min().orElse(0)+.5:layer.low()-.025,hi=layer.high()==null?lo+.12:Math.min(layer.high(),slice)+1.025;
      var ps=layer.points();boolean closed=layer.geometryIssue().isEmpty();for(int i=0;i<ps.size();i++){var a=ps.get(i);var n=ps.get((i+1)%ps.size());if(i+1==ps.size()&&!closed){var P=project(a.x()+cornerOffset,lo,a.z()+cornerOffset);if(inside(P.x(),P.y()))g.fill((int)P.x()-2,(int)P.y()-2,(int)P.x()+3,(int)P.y()+3,ink);break;}P A=project(a.x()+cornerOffset,lo,a.z()+cornerOffset),B=project(n.x()+cornerOffset,lo,n.z()+cornerOffset),C=project(n.x()+cornerOffset,hi,n.z()+cornerOffset),D=project(a.x()+cornerOffset,hi,a.z()+cornerOffset);
        if(closed&&(inspect==null||!showBlocks))fill(g,new P[]{A,B,C,D},0x28000000|(ink&0xffffff));line(g,A,B,ink);line(g,C,D,ink);line(g,A,D,ink);}
   }
   if(inspect!=null){var markers=new ArrayList<>(inspect.marks());markers.sort(Comparator.comparingDouble(m->project(m.x()+.5,m.y()+.6,m.z()+.5).depth()));for(var m:markers){
      if(m.y()>slice)continue;var p=project(m.x()+.5,m.y()+.75,m.z()+.5);int px=(int)Math.round(p.x),py=(int)Math.round(p.y);
      if(!inside(px,py))continue;int c=switch(m.kind()){case "CHEST","REWARD"->0xffe6c58e;case "GATE"->0xffa4afbd;case "MOB","SPAWN"->0xffb49ee1;default->0xff84d7ae;};
      g.fill(px-3,py-3,px+4,py+4,0xff18231f);g.fill(px-2,py-2,px+3,py+3,c);
      if(zoom>1.3&&!small)g.text(font,m.label(),px+5,py-4,c);
   }}
   g.disableScissor();
   g.text(font,small?"3D · точная форма":"3D · локальная камера",x+7,y+6,0xffd0cbbb);
   if(!small){String quality=inspect==null?"контур":inspect.truncated()?"снимок / шаг "+inspect.step():"видимые блоки · точные позиции";g.text(font,quality,x+7,y+h-15,0xffb2bdb2);}
 }
 private P project(double x,double y,double z){double X=x-cx-tx,Y=y-cy-ty,Z=z-cz-tz;double c=Math.cos(yaw),s=Math.sin(yaw),p=Math.cos(pitch),q=Math.sin(pitch);double u=X*c-Z*s,v=X*s+Z*c;return new P(this.x+w*.5+u*scale,this.y+h*.53-(Y*p-v*q)*scale,Y*q+v*p);}
 private static int shade(int c,double f){return (c&0xff000000)|Math.min(255,(int)(((c>>16)&255)*f))<<16|Math.min(255,(int)(((c>>8)&255)*f))<<8|Math.min(255,(int)((c&255)*f));}
 private void cube(StudioFrame.InspectBlock a){double X=a.x(),Y=a.y(),Z=a.z();int col=0xff000000|(a.color()==0?0x777a72:a.color());
    var p=new P[]{project(X,Y,Z),project(X+1,Y,Z),project(X+1,Y,Z+1),project(X,Y,Z+1),project(X,Y+1,Z),project(X+1,Y+1,Z),project(X+1,Y+1,Z+1),project(X,Y+1,Z+1)};
    double sx=Math.sin(yaw)*Math.cos(pitch),sy=Math.sin(pitch),sz=Math.cos(yaw)*Math.cos(pitch);int x=a.x(),y=a.y(),z=a.z();
    if(sy>=0&&open(x,y+1,z))add(p,new int[]{4,5,6,7},shade(col,1.15));
    if(sy<0&&open(x,y-1,z))add(p,new int[]{0,1,2,3},shade(col,.6));
    if(sz<=0&&open(x,y,z-1))add(p,new int[]{0,1,5,4},shade(col,.82));
    if(sx>=0&&open(x+1,y,z))add(p,new int[]{1,2,6,5},shade(col,.67));
    if(sz>=0&&open(x,y,z+1))add(p,new int[]{2,3,7,6},shade(col,.82));
    if(sx<=0&&open(x-1,y,z))add(p,new int[]{3,0,4,7},shade(col,.67));}
 private boolean open(int x,int y,int z){return y>slice||!occupied.contains(net.minecraft.core.BlockPos.asLong(x,y,z));}
 private void add(P[] p,int[] i,int c){var q=Arrays.stream(i).mapToObj(k->p[k]).toArray(P[]::new);double depth=Arrays.stream(q).mapToDouble(P::depth).average().orElse(0);faces.add(new Face(q,c,depth));}
 private void line(GuiGraphicsExtractor g,P a,P b,int c){
   double dx=b.x-a.x,dy=b.y-a.y;int steps=Math.min(1400,Math.max(1,(int)Math.ceil(Math.max(Math.abs(dx),Math.abs(dy)))));
   for(int i=0;i<=steps;i++){int px=(int)Math.round(a.x+dx*i/steps),py=(int)Math.round(a.y+dy*i/steps);if(inside(px,py))g.fill(px,py,px+1,py+1,c);}
 }
 private void fill(GuiGraphicsExtractor g,P[] p,int c){
   int low=Math.max(y+1,(int)Math.floor(Arrays.stream(p).mapToDouble(P::y).min().orElse(0))),hi=Math.min(y+h-1,(int)Math.ceil(Arrays.stream(p).mapToDouble(P::y).max().orElse(0)));
   double[] hits=new double[p.length];int stride=miniature?2:1;for(int yy=low;yy<=hi;yy+=stride){int n=0;double y0=yy+.5;for(int i=0,j=p.length-1;i<p.length;j=i++){P a=p[j],b=p[i];if((a.y>y0)!=(b.y>y0))hits[n++]=a.x+(b.x-a.x)*(y0-a.y)/(b.y-a.y);}if(n<2)continue;Arrays.sort(hits,0,n);for(int i=0;i+1<n;i+=2){int l=Math.max(x+1,(int)Math.floor(hits[i])),r=Math.min(x+w-1,(int)Math.ceil(hits[i+1]));if(r>l)g.fill(l,yy,r,Math.min(y+h-1,yy+stride),c);}}
 }
}
