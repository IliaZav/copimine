package me.copimine.photomap;

import java.util.ArrayList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;

/** Run only on the server thread, after the entire authorized project has been decoded. */
final class PhotoPrinter {
    private static int slot(int i){return i==36 ? Inventory.SLOT_OFFHAND : i;}
    static String deliver(ServerPlayer player,PhotoService.Print job){
        if(job==null)return "Картина недоступна. Проверьте код и статус в альбоме.";
        var inv=player.getInventory();
        var before=new ItemStack[37];
        var after=new ItemStack[37];
        int[] blanks=new int[37];
        boolean[] free=new boolean[36], bags=new boolean[36];
        var plain=new ItemStack(Items.MAP);
        for(int i=0;i<37;i++){
            var stack=inv.getItem(slot(i));
            before[i]=stack.copy();
            if(ItemStack.isSameItemSameComponents(stack,plain))blanks[i]=stack.getCount();
            if(i<36){
                free[i]=stack.isEmpty();
                var contents=stack.get(DataComponents.BUNDLE_CONTENTS);
                bags[i]=contents!=null&&contents.isEmpty()&&stack.getCount()==1&&stack.getItem() instanceof net.minecraft.world.item.BundleItem;
            }
        }
        int count=job.work().count();
        var plan=PrintPlan.calculate(count,blanks,free,bags);
        if(plan.error()!=null)return plan.error()+" Карты не списаны.";
        // Build every item and every replacement stack before the first inventory write.
        try{
            for(int i=0;i<37;i++)if(plan.debit()[i]>0)
                after[i]=before[i].copyWithCount(blanks[i]-plan.debit()[i]);
            var maps=new ArrayList<ItemStack>(count);
            for(var part:job.parts())maps.add(PhotoIndex.print(player.level(),part.asset(),part.pixels()));
            if(maps.size()!=count)throw new IllegalStateException("Incomplete photo");
            int cursor=0;
            for(int i:plan.bags()){
                var contents=new BundleContents.Mutable();
                int end=Math.min(count,cursor+64);
                // Vanilla removes the most recently inserted map first.
                for(int n=end-1;n>=cursor;n--)if(contents.tryInsert(maps.get(n).copy())!=1)
                    throw new IllegalStateException("Bundle refused map");
                cursor=end;
                after[i]=before[i].copy();
                after[i].set(DataComponents.BUNDLE_CONTENTS,contents.toImmutable());
            }
            for(int i:plan.slots())after[i]=maps.get(cursor++);
            if(cursor!=count)throw new IllegalStateException("No room for remaining maps");
            for(int i=0;i<37;i++)if(!ItemStack.matches(before[i],inv.getItem(slot(i))))
                return "Инвентарь изменился. Повторите команду. Карты не списаны.";
            try{
                for(int i=0;i<37;i++)if(after[i]!=null)inv.setItem(slot(i),after[i]);
                inv.setChanged();
                player.containerMenu.broadcastChanges();
            }catch(RuntimeException error){
                for(int i=0;i<37;i++)if(after[i]!=null)inv.setItem(slot(i),before[i]);
                inv.setChanged();
                player.containerMenu.broadcastChanges();
                throw error;
            }
        }catch(RuntimeException error){
            System.getLogger("CopiMinePhotos").log(System.Logger.Level.WARNING,"Photo print failed",error);
            return "Печать отменена. Пустые карты сохранены.";
        }
        return "«"+job.work().title()+"» · "+job.work().cols()+" × "+job.work().rows()+
            ". Карт выдано: "+count+". Пустых карт списано: "+count+"."+
            (plan.bags().isEmpty()?"":" Использовано мешков: "+plan.bags().size()+".");
    }
}
