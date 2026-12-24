package me.copimine.waves.echo;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.*;import net.minecraft.core.registries.*;import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.entity.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.*;import java.util.UUID;
public final class EchoCurtain implements ModInitializer{
 public static final Identifier ID=Identifier.fromNamespaceAndPath("copimine_waveplay","echo_brick");
 static final ResourceKey<Block> KEY=ResourceKey.create(Registries.BLOCK,ID);
 public static final Block BRICK=new Cover(BlockBehaviour.Properties.ofFullCopy(Blocks.POLISHED_BLACKSTONE).setId(KEY).strength(.65f,3.0f).noLootTable().pushReaction(PushReaction.IMMOVEABLE));
 public static BlockEntityType<Mark> TYPE;
 @Override public void onInitialize(){Registry.register(BuiltInRegistries.BLOCK,KEY,BRICK);TYPE=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,ID,FabricBlockEntityTypeBuilder.create(Mark::new,BRICK).build());}
 static final class Cover extends Block implements EntityBlock{
  Cover(Properties properties){super(properties);}
  public BlockEntity newBlockEntity(BlockPos at,BlockState s){return new Mark(at,s);}
  public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level w,BlockState s,BlockEntityType<T> type){
   return w instanceof ServerLevel&&type==TYPE?(world,p,state,be)->{if(be instanceof Mark mark&&world instanceof ServerLevel sw&&((sw.getGameTime()+p.asLong())&3L)==0L)mark.service(sw);}:null;
  }
 }
 public static final class Mark extends BlockEntity{
  Claim lease;public Mark(BlockPos at,BlockState s){super(TYPE,at,s);}
  void claim(Claim c){if(lease!=null)throw new IllegalStateException("block already claimed");lease=c;setChanged();}
  public Claim claim(){return lease;}
  public boolean retire(ServerLevel w,Claim expected,boolean pieces){var p=getBlockPos();
   if(expected==null||w.getBlockEntity(p)!=this||!expected.sameBlock(w.dimension().identifier().toString(),p.asLong(),lease)||!w.getBlockState(p).is(BRICK))return false;
   int state=Block.getId(w.getBlockState(p));boolean gone=w.removeBlock(p,false);if(gone&&pieces)w.levelEvent(2001,p,state);return gone;
  }
  void service(ServerLevel w){var c=lease;if(c==null||!c.at(w.dimension().identifier().toString(),getBlockPos().asLong()))return;long t=w.getGameTime();
   // Plain time is persisted in game ticks; if another addon isn't present never grant new placements. All existing leased blocks still self-expire.
   var entity=w.getEntity(c.actor());var p=w.getServer().getPlayerList().getPlayer(c.owner());
   var service=me.copimine.fabric.event.RiftService.get();long generation=service==null?-1:service.bossGeneration();
   boolean live=service!=null&&entity instanceof me.copimine.fabric.RiftMobs.Echo e&&p!=null&&EchoCoverPlay.duel(service,w,e,p);
   if(c.stale(generation,t,live))retire(w,c,true);
  }
  @Override protected void saveAdditional(ValueOutput out){super.saveAdditional(out);if(lease==null)return;var c=lease;out.putLong("gen",c.generation());out.putString("dim",c.dimension());out.putLong("at",c.position());out.putString("echo",c.actor().toString());out.putString("duelist",c.owner().toString());out.putString("lease",c.nonce().toString());out.putLong("born",c.planted());out.putLong("until",c.expires());}
  @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);lease=null;
    try{lease=new Claim(in.getLongOr("gen",-1),in.getStringOr("dim",""),in.getLongOr("at",Long.MIN_VALUE),UUID.fromString(in.getStringOr("echo","")),UUID.fromString(in.getStringOr("duelist","")),UUID.fromString(in.getStringOr("lease","")),in.getLongOr("born",-1),in.getLongOr("until",-1));}catch(IllegalArgumentException ex){/* A broken or actorless claim is never a reason to erase an arbitrary placed block. */}
  }
 }
}
