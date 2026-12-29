package me.copimine.fabric.brew;
import java.util.*;import com.google.gson.*;import net.minecraft.core.BlockPos;import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;import net.minecraft.world.*;import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.HopperBlockEntity;import net.minecraft.network.chat.Component;import net.minecraft.sounds.*;
/** Paid fungible units kept at their physical, per-machine coordinates; no inventory copy to other
 * branches. Primary buffers remain ABI-compatible with R102 and keep older hand/golem actions. */
final class BranchSlots {
 static final int CASK=1,TRAY=2,PRESS=4;
 record Batch(String name,long stamp,float quality,int tint){}
 static final class Slot{final int kind;int qty,hits,age;long last;Batch batch;Slot(int k){kind=k;}}
 final Map<BlockPos,Slot> slots=new HashMap<>();int cursor,pressCursor;
 boolean empty(){return slots.values().stream().noneMatch(a->a.qty>0);}
 boolean valid(BrewGraph.Topology t){return slots.entrySet().stream().allMatch(e->e.getValue().qty<=0||t.branches().stream().anyMatch(x->x.core().equals(e.getKey())&&x.kind()==e.getValue().kind));}
 int kind(BrewLabModule.Still s,BlockPos p){for(var b:s.topo.branches())if(b.core().equals(p))return b.kind();
    if(p.equals(s.topo.barrelPos()))return CASK;if(p.equals(s.topo.powderPos()))return TRAY;if(p.equals(s.topo.pressPos()))return PRESS;return 0;}
 static int cap(int k){return k==CASK?4:k==TRAY?2:1;}
 Slot extra(BrewLabModule.Still s,BlockPos p){int k=kind(s,p);return k<1?null:slots.computeIfAbsent(p,x->new Slot(k));}
 boolean main(BrewLabModule.Still s,BlockPos p){return p.equals(s.topo.barrelPos())||p.equals(s.topo.powderPos())||p.equals(s.topo.pressPos());}
 int qty(BrewLabModule.Still s,BlockPos p){if(p.equals(s.topo.barrelPos()))return Math.round(s.barrelFill*4);if(p.equals(s.topo.powderPos()))return Math.round(s.powderFill*2);
  if(p.equals(s.topo.pressPos()))return s.pressLoaded?1:0;var a=slots.get(p);return a==null?0:a.qty;}
 Batch batch(BrewLabModule.Still s,BlockPos p){if(p.equals(s.topo.barrelPos()))return new Batch(s.barrelRecipeId,s.barrelStamp,s.barrelQuality,s.barrelTint);
  if(p.equals(s.topo.powderPos()))return new Batch(s.powderRecipeId,s.powderStamp,s.powderQuality,s.powderTint);if(p.equals(s.topo.pressPos()))return new Batch(s.pressRecipeId,s.pressStamp,s.pressQuality,s.pressTint);var a=slots.get(p);return a==null?null:a.batch;}
 boolean fits(BrewLabModule.Still s,BlockPos p,Batch spec){int n=qty(s,p);if(n>=cap(kind(s,p)))return false;if(n==0)return true;var have=batch(s,p);return have!=null&&have.stamp==spec.stamp&&Objects.equals(have.name,spec.name);}
 void put(BrewLabModule.Still s,BlockPos p,Batch b){int k=kind(s,p);boolean fresh=qty(s,p)==0;
    if(p.equals(s.topo.barrelPos())){if(fresh){s.barrelQuality=b.quality;s.barrelStamp=b.stamp;s.barrelRecipeId=b.name;s.barrelTint=b.tint;s.barrelAgingTicks=0;s.barrelAgingTier=0;}s.barrelFill+=.25f;return;}
    if(p.equals(s.topo.powderPos())){if(fresh){s.powderQuality=b.quality;s.powderStamp=b.stamp;s.powderRecipeId=b.name;s.powderTint=b.tint;}s.powderFill+=.50f;return;}
    if(p.equals(s.topo.pressPos())){s.pressQuality=b.quality;s.pressStamp=b.stamp;s.pressRecipeId=b.name;s.pressTint=b.tint;s.pressLoaded=true;s.pressHits=0;return;}
    var a=extra(s,p);if(fresh){a.batch=b;a.age=0;a.hits=0;}a.qty++;}
 void take(BrewLabModule.Still s,BlockPos p){if(p.equals(s.topo.barrelPos())){s.barrelFill-=.25f;if(s.barrelFill==0){s.barrelAgingTicks=0;s.barrelAgingTier=0;}return;}
    if(p.equals(s.topo.powderPos())){s.powderFill-=.5f;return;}if(p.equals(s.topo.pressPos())){s.pressLoaded=false;s.pressHits=0;return;}
    var a=slots.get(p);if(--a.qty==0)slots.remove(p);}
 List<Map.Entry<Integer,BlockPos>> nodes(BrewLabModule.Still s,int role,int from){return StillCircuit.nodes(s.topo).entrySet().stream().filter(e->kind(s,e.getValue())==role&&s.circuit.feeds(from,e.getKey())).sorted(Comparator.comparingInt(Map.Entry::getKey)).toList();}
 int distribute(BrewLabModule.Still s,int units){int role=BrewGraph.finalForm(s.recipeId)==CASK?CASK:TRAY;var ends=nodes(s,role,0);if(ends.isEmpty())return 0;
    var b=new Batch(s.recipeId,s.batchTimestamp,s.quality,role==CASK?s.targetTint:BrewPalette.blendTint(s.targetTint,0xF5F8FC,.45f));int moved=0;while(moved<units){boolean yes=false;
      for(int k=0;k<ends.size();k++){int i=Math.floorMod(cursor+k,ends.size());var p=ends.get(i).getValue();if(!fits(s,p,b))continue;put(s,p,b);moved++;cursor=(i+1)%ends.size();yes=true;break;}if(!yes)break;}return moved;}
 boolean advance(BrewLabModule.Still s,long now){boolean change=false;for(var a:slots.values())if(a.kind==CASK&&a.qty>0)a.age=Math.min(5400,a.age+20);
    for(var e:StillCircuit.nodes(s.topo).entrySet()){var p=e.getValue();if(kind(s,p)!=TRAY||qty(s,p)==0)continue;var b=batch(s,p);if(b==null||BrewGraph.finalForm(b.name)!=PRESS)continue;var sinks=nodes(s,PRESS,e.getKey());
      for(int j=0;j<sinks.size();j++){int i=(pressCursor+j)%sinks.size();var g=sinks.get(i);if(!fits(s,g.getValue(),b)||now/20%Math.max(1,(s.circuit.distance(e.getKey(),g.getKey())+3)/4)!=0)continue;
         put(s,g.getValue(),b);take(s,p);pressCursor=(i+1)%sinks.size();change=true;break;}}return change;}
 byte tier(Slot a){return (byte)(a.age>=5400?3:a.age>=3000?2:a.age>=1200?1:0);}
 ItemStack product(BrewLabModule lab,Slot a){var b=a.batch;return lab.buildProductStack(b.name,(byte)a.kind,a.kind==CASK?tier(a):0,b.quality,b.stamp);}
 void award(ServerPlayer p,ItemStack st){BrewLabModule.giveOrDrop(p,st);}
 boolean inlet(BrewLabModule lab,BrewLabModule.Still s,int role,ItemStack it){var p=StillCircuit.nodes(s.topo).get(role);if(p==null||kind(s,p)!=PRESS||qty(s,p)!=0||!BrewLabModule.pressInput(it))return false;
   var d=it.get(DataComponents.CUSTOM_DATA);if(d==null)return false;var t=d.copyTag();String key=t.getStringOr("cm_brew_id","");long serial=t.getLongOr("cm_brew_timestamp",0);
   if(serial<=0||key.isEmpty())return false;put(s,p,new Batch(key,serial,Math.clamp(t.getIntOr("cm_brew_quality",50)/100f,0f,1f),BrewPalette.tint(key)));return true;}
 String description(BrewLabModule.Still s,BlockPos p){
    int k=kind(s,p),n=qty(s,p);String brand=k==CASK?"Бочка":k==TRAY?"Выпариватель":"Пресс";
    String head=brand+" · "+n+"/"+cap(k);
    if(n==0)return head+(k==PRESS?" · ждёт гранулят с выпаривателя":" · ждёт продукт из котла");
    var paid=batch(s,p);head+=" · "+BrewPalette.displayName(paid.name);
    if(k==CASK)return head+" · ПКМ пустой бутылкой или через воронки";
    if(k==TRAY)return head+(BrewGraph.finalForm(paid.name)==PRESS?" · гранулят для пресса":" · ПКМ щёткой");
    var slot=slots.get(p);int hits=p.equals(s.topo.pressPos())?s.pressHits:slot==null?0:slot.hits;
    return head+" · пресс "+hits+"/3 · ПКМ пустой рукой";
 }
 InteractionResult use(BrewLabModule lab,BrewLabModule.Still s,BlockPos p,ServerPlayer pl,ItemStack hand,long now){int role=StillCircuit.node(s.topo,p),k=kind(s,p);if(role<8)return InteractionResult.PASS;
    if(k==PRESS&&inlet(lab,s,role,hand)){if(!pl.getAbilities().instabuild)hand.shrink(1);return InteractionResult.SUCCESS;}
    Slot a=slots.get(p);if(a==null||a.qty==0){if(hand.isEmpty()){pl.sendOverlayMessage(Component.literal(description(s,p)));return InteractionResult.SUCCESS;}return InteractionResult.PASS;}
    if(k==CASK&&!hand.is(Items.GLASS_BOTTLE)||k==TRAY&&!BrewPalette.isScrapeTool(hand)||k==PRESS&&!hand.isEmpty()){if(hand.isEmpty()){pl.sendOverlayMessage(Component.literal(description(s,p)));return InteractionResult.SUCCESS;}return InteractionResult.PASS;}
    var item=product(lab,a);if(item.isEmpty())return InteractionResult.FAIL;if(k==PRESS){if(now-a.last<9)return InteractionResult.SUCCESS;if(a.hits>=2&&FactoryHoppers.presentOutput(s,role)&&!FactoryHoppers.room(s,role,item)){pl.sendOverlayMessage(Component.literal("Выход пресса заполнен или заблокирован · освободи воронку"));return InteractionResult.SUCCESS;}
      a.last=now;a.hits++;motion(lab,s,p,a);s.level.playSound(null,p,SoundEvents.ANVIL_USE,SoundSource.BLOCKS,.56f,1.05f+a.hits*.04f);if(a.hits<3){pl.sendOverlayMessage(Component.literal(description(s,p)));return InteractionResult.SUCCESS;}}
    if(k!=PRESS)motion(lab,s,p,a);
    if(k==CASK&&!pl.getAbilities().instabuild)hand.shrink(1);take(s,p);if(k!=PRESS||!FactoryHoppers.emit(s,role,item))award(pl,item);
    lab.broadcastStill(s,false);
    if(k==CASK)s.level.playSound(null,p,SoundEvents.BOTTLE_FILL,SoundSource.BLOCKS,.72f,1f);return InteractionResult.SUCCESS;}
 private void motion(BrewLabModule lab,BrewLabModule.Still s,BlockPos p,Slot a){
    byte event=a.kind==PRESS?BrewWire.EV_PRESS:a.kind==TRAY?BrewWire.EV_SCRAPE:BrewWire.EV_BOTTLE;
    lab.sendEvent(s.level,p,event,a.batch.tint,a.kind==PRESS?.5f+a.hits*.25f:1f,0);
    if(a.kind==PRESS&&a.hits<3)lab.broadcastStill(s,false);
 }
 void drain(BrewLabModule lab,BrewLabModule.Still s,FactoryHoppers.Port port,HopperBlockEntity out){var p=StillCircuit.nodes(s.topo).get(port.role());if(p==null)return;var a=slots.get(p);if(a==null||a.qty<=0||a.kind==PRESS)return;
    var item=product(lab,a);int dest=FactoryHoppers.slot(out,item);if(dest<0)return;if(a.kind==TRAY&&BrewGraph.finalForm(a.batch.name)==PRESS&&!nodes(s,PRESS,port.role()).isEmpty())return;
    if(a.kind==CASK){var src=FactoryHoppers.sourceBottle(s,port.role());if(src==null)return;int n=FactoryHoppers.bottleSlot(src);if(n<0)return;FactoryHoppers.debit(src,n,ItemStack.EMPTY);}motion(lab,s,p,a);take(s,p);FactoryHoppers.give(out,dest,item);lab.broadcastStill(s,false);}
 float fill(BrewLabModule.Still s,BlockPos p){int k=kind(s,p);var slot=slots.get(p);return k==PRESS?(slot==null||slot.qty==0?0:(1+slot.hits)*.25f):qty(s,p)/(float)cap(k);}
 boolean connectedPress(BrewLabModule.Still s,BlockPos from){return from!=null&&!nodes(s,PRESS,StillCircuit.node(s.topo,from)).isEmpty();}
 List<BrewWire.Receiver> readouts(BrewLabModule.Still s){List<BrewWire.Receiver> links=new ArrayList<>();for(var a:s.topo.branches()){var p=a.core();var b=batch(s,p);links.add(new BrewWire.Receiver(p,(byte)a.kind(),fill(s,p),b==null?s.mixTint:b.tint,a.kind()==CASK&&slots.get(p)!=null?tier(slots.get(p)):0));}return List.copyOf(links);}
 BlockPos extraForWork(BrewLabModule.Still s,BlockPos job){if(job==null)return null;for(var a:s.topo.branches())if(job.equals(s.atMachine(a.core())))return a.core();return null;}
 ItemStack worker(BrewLabModule lab,BrewLabModule.Still s,BlockPos core,BrewGolemManager.TaskKind task,ItemStack carry,long now){
   int node=StillCircuit.node(s.topo,core),k=kind(s,core);if(node<8||!lab.currentRoute(s,now))return carry;
   if(task==BrewGolemManager.TaskKind.PRESS_LOAD)return inlet(lab,s,node,carry)?ItemStack.EMPTY:carry;
   var a=slots.get(core);if(a==null||a.qty<1)return carry;
   if(k==CASK&&(task!=BrewGolemManager.TaskKind.COLLECT_BARREL||!carry.is(Items.GLASS_BOTTLE)||carry.getCount()!=1))return carry;
   if(k==TRAY&&(task!=BrewGolemManager.TaskKind.COLLECT_POWDER||!carry.isEmpty()||BrewGraph.finalForm(a.batch.name)==PRESS&&connectedPress(s,core)))return carry;
   var result=product(lab,a);if(result.isEmpty())return carry;if(k==PRESS){if(task!=BrewGolemManager.TaskKind.PRESS_STRIKE||!carry.isEmpty()||now-a.last<9)return carry;
       if(a.hits>=2&&FactoryHoppers.presentOutput(s,node)&&!FactoryHoppers.room(s,node,result))return carry;a.last=now;a.hits++;motion(lab,s,core,a);s.level.playSound(null,core,SoundEvents.ANVIL_USE,SoundSource.BLOCKS,.56f,1.05f+a.hits*.04f);if(a.hits<3)return carry;}
   if(k!=PRESS)motion(lab,s,core,a);
   take(s,core);lab.broadcastStill(s,false);return k==PRESS&&FactoryHoppers.emit(s,node,result)?ItemStack.EMPTY:result;}
 void save(JsonObject rec){rec.addProperty("forkCursor",cursor);rec.addProperty("pressCursor",pressCursor);JsonArray list=new JsonArray();for(var p:new TreeSet<>(slots.keySet())){var s=slots.get(p);if(s.qty==0||s.batch==null)continue;var v=new JsonObject();v.addProperty("pos",p.asLong());v.addProperty("role",s.kind);v.addProperty("qty",s.qty);v.addProperty("age",s.age);v.addProperty("hits",s.hits);v.addProperty("last",s.last);v.addProperty("id",s.batch.name);v.addProperty("stamp",s.batch.stamp);v.addProperty("quality",s.batch.quality);v.addProperty("tint",s.batch.tint);list.add(v);}rec.add("forks",list);}
 void load(JsonObject rec){if(!rec.has("forks"))return;var list=rec.getAsJsonArray("forks");if(list.size()>12)throw new IllegalArgumentException("fork count");cursor=Math.clamp(rec.get("forkCursor").getAsInt(),0,15);pressCursor=Math.clamp(rec.get("pressCursor").getAsInt(),0,15);for(var row:list){var j=row.getAsJsonObject();int k=j.get("role").getAsInt(),num=j.get("qty").getAsInt();String id=j.get("id").getAsString();long stamp=j.get("stamp").getAsLong();float quality=j.get("quality").getAsFloat();var core=BlockPos.of(j.get("pos").getAsLong());if(k!=CASK&&k!=TRAY&&k!=PRESS||num<1||num>cap(k)||!Float.isFinite(quality)||id.isEmpty()||id.length()>128||stamp<=0||slots.containsKey(core))throw new IllegalArgumentException("invalid branch buffer");
    Slot s=new Slot(k);s.qty=num;s.age=Math.clamp(j.get("age").getAsInt(),0,5400);s.hits=Math.clamp(j.get("hits").getAsInt(),0,2);s.last=j.get("last").getAsLong();s.batch=new Batch(id,stamp,quality,j.get("tint").getAsInt());slots.put(core,s);}}
}
