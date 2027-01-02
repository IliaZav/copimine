package me.copimine.client;
import java.nio.file.*;import java.util.*;
import net.minecraft.client.resources.model.cuboid.*;
import net.minecraft.resources.Identifier;
public final class CoreModelCheck {
 public static void main(String[] args)throws Exception{
  int n=0;var base=Path.of(args[0]);for(String id:List.of("slumbering_core","awakened_core")){
   var model=CuboidModel.fromStream(Files.newBufferedReader(base.resolve("assets/copimine/models/item/"+id+".json")));
   var shape=(UnbakedCuboidGeometry)model.geometry();
   if(shape.elements().size()!=16||model.textureSlots().values().size()!=5)throw new AssertionError();
   for(var el:shape.elements()){if(el.faces().size()!=6)throw new AssertionError();n+=el.faces().size();}
   System.out.println("NATIVE_MODEL "+id+" "+model.textureSlots().values().get("gem"));
  }
  var a=Identifier.fromNamespaceAndPath("copimine","awakened_core");var d=Identifier.fromNamespaceAndPath("copimine","slumbering_core");var foreign=Identifier.fromNamespaceAndPath("minecraft","paper");
  if(!OfferingSkin.owns(0,3,8.5,64,.5,8.5,63.5,.5,a)||!OfferingSkin.owns(0,3,8.5,64,.5,8.5,63.5,.5,d))throw new AssertionError("skin not present");
  for(int hp=0;hp<=3;hp++)for(int x=0;x<3;x++)for(int y=0;y<4;y++)for(var model:List.of(a,d,foreign)){
   boolean result=OfferingSkin.owns(hp,3,.5,64,.5,.5+x,63.5+y,.5,model), want=(hp==0&&x==0&&y==0&&model!=foreign);
   if(result!=want)throw new AssertionError("wrong skin scope");n++;
  }
  System.out.println("CORE_MODEL_CODEC_PASS tests="+n+" native26.4=true openGLStarted=false exactMatchingOnly=true");
 }
}
