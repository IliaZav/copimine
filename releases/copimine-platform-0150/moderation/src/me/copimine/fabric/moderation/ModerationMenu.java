package me.copimine.fabric.moderation;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;

final class ModerationMenu extends ChestMenu {
    private final ServerPlayer owner;
    private static final String P="/cmadmin moderation ";
    static void open(ServerPlayer admin){
        if(!ModerationModule.admin(admin))return;
        admin.openMenu(new SimpleMenuProvider((id,inventory,player)->new ModerationMenu(id,inventory,admin),
            Component.literal("CopiMine • Модерация")));
    }
    private ModerationMenu(int id,Inventory inv,ServerPlayer owner){
        super(MenuType.GENERIC_9x3,id,inv,contents(owner),3);this.owner=owner;
    }
    private static SimpleContainer contents(ServerPlayer p){
        var c=new SimpleContainer(27);
        c.setItem(1,icon(Items.SPYGLASS,"История блока","Посмотри на блок перед открытием, затем нажми."));
        c.setItem(3,icon(Items.BRICKS,"Предпросмотр восстановления","Выбери позицию, радиус и UUID из журнала.","Чужие правки, контейнеры и сложные блоки пропускаются."));
        var b=BlockAudit.live;
        if(b!=null && b.pending(p)!=null)
            c.setItem(5,icon(Items.RECOVERY_COMPASS,"Подтверждение предпросмотра","Мир изменится только после подтверждения в чате."));
        else c.setItem(5,icon(Items.FLINT,"Нет предпросмотра","Сначала проверь изменения, затем открой меню снова."));
        c.setItem(7,icon(Items.BOOK,"Журнал дел","Недавние действия и причины."));
        c.setItem(10,icon(Items.PAPER,"Предупредить","Впиши ник игрока и понятную причину."));
        c.setItem(12,icon(Items.IRON_BOOTS,"Исключить из сессии","Кик без блокировки повторного входа."));
        c.setItem(14,icon(Items.CLOCK,"Временный бан","Впиши срок в минутах и причину."));
        c.setItem(16,icon(Items.BARRIER,"Постоянный бан","Без причины действие не выполняется."));
        c.setItem(22,icon(Items.TRIPWIRE_HOOK, "Снять бан","Укажи UUID и причину отмены."));
        return c;
    }
    private static ItemStack icon(Item item,String name,String... details){
        var s=new ItemStack(item);
        s.set(DataComponents.CUSTOM_NAME,Component.literal(name).withStyle(ChatFormatting.WHITE));
        s.set(DataComponents.LORE,new ItemLore(java.util.Arrays.stream(details).<Component>map(t->
            Component.literal(t).withStyle(ChatFormatting.GRAY)).toList()));
        return s;
    }
    @Override public boolean stillValid(Player player){return player==owner&&ModerationModule.admin(owner);}
    @Override public ItemStack quickMoveStack(Player player,int index){return ItemStack.EMPTY;}
    @Override public void clicked(int index,int button,ContainerInput mode,Player player){
        if(!stillValid(player)||button!=0||mode!=ContainerInput.PICKUP)return;
        // These slots are controls, not inventory items. No default click path.
        switch(index){
            case 1->{owner.closeContainer();ModerationModule.look(owner);}
            case 3->{owner.closeContainer();ModerationModule.suggest(owner,"Настроить предпросмотр",P+"preview ~ ~ ~ 2 ");}
            case 5->{
                var b=BlockAudit.live;var preview=b==null?null:b.pending(owner);
                if(preview!=null){
                    owner.closeContainer();
                    ModerationModule.suggest(owner,"Подставить подтверждение (не выполняет само)",P+"apply "+preview.lease());
                }
            }
            case 7->{owner.closeContainer();ModerationModule.history(owner);}
            case 10->{owner.closeContainer();ModerationModule.suggest(owner,"Указать игрока и причину",P+"warn ");}
            case 12->{owner.closeContainer();ModerationModule.suggest(owner,"Указать игрока и причину",P+"kick ");}
            case 14->{owner.closeContainer();ModerationModule.suggest(owner,"Указать игрока, минуты и причину",P+"tempban ");}
            case 16->{owner.closeContainer();ModerationModule.suggest(owner,"Указать игрока и причину",P+"ban ");}
            case 22->{owner.closeContainer();ModerationModule.suggest(owner,"Указать UUID и причину",P+"unban ");}
            default->{ }
        }
    }
}
