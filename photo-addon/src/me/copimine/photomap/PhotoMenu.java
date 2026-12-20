package me.copimine.photomap;

import java.net.URI;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

final class PhotoMenu extends ChestMenu {
    private static final int[] GRID={2,3,4,5,6,7,10,11,12,13,14,15};
    static final int FIRST=2;
    private static final int HELP=18, STATE=22, SUPPORT=26;
    private static final URI UPLOAD=URI.create("https://copimine.ru/photo-maps");
    private static final URI CONTACT=URI.create("https://copimine.ru/support");

    private final PhotoMapMod mod;
    private final ServerPlayer owner;
    private final ServerLevel level;
    private final BlockPos station;
    private final SimpleContainer buttons;
    private List<PhotoService.Work> photos=List.of();
    private boolean resolved,working;
    private long nextClickNanos;
    PhotoMenu(int id,ServerPlayer owner,BlockPos station,PhotoMapMod mod){
        this(id,owner,station,mod,new SimpleContainer(27));
    }
    private PhotoMenu(int id,ServerPlayer owner,BlockPos station,PhotoMapMod mod,SimpleContainer buttons){
        super(MenuType.GENERIC_9x3,id,owner.getInventory(),buttons,3);
        this.mod=mod;this.owner=owner;this.level=owner.level();this.station=station.immutable();this.buttons=buttons;
        buttons.setItem(HELP,button(Items.WRITABLE_BOOK,"Загрузить фотографию","Открывает страницу в браузере"));
        buttons.setItem(STATE,button(Items.CLOCK,"Проверяем карточки"));
        buttons.setItem(SUPPORT,button(Items.PAPER,"Поддержка","Жалоба, апелляция или помощь"));
    }
    boolean resolved(){return resolved;}
    int count(){return photos.size();}
    boolean busy(){return working;}
    boolean current(){return owner.containerMenu==this&&stillValid(owner);}
    @Override public boolean stillValid(Player p){
        return p==owner && PhotoMapMod.ready(owner) && level==owner.level() && PhotoMapMod.near(owner,level,station);
    }
    static ItemStack button(Item base,String title,String... lines){
        var item=new ItemStack(base);
        item.set(DataComponents.CUSTOM_NAME,Component.literal(title).withStyle(ChatFormatting.AQUA,ChatFormatting.BOLD));
        item.set(DataComponents.LORE,new ItemLore(java.util.Arrays.stream(lines)
           .<Component>map(v->Component.literal(v).withStyle(ChatFormatting.GRAY)).toList()));
        return item;
    }
    private void msg(String s){owner.sendSystemMessage(Component.literal(s).withStyle(ChatFormatting.GOLD));}
    private void link(URI address,String desc){
        owner.closeContainer();
        var shown=Component.literal(desc).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
            .withUnderlined(true).withClickEvent(new ClickEvent.OpenUrl(address))
            .withHoverEvent(new HoverEvent.ShowText(Component.literal(address.toString()))));
        owner.sendSystemMessage(shown);
    }
    void list(List<PhotoService.Work> result){
        if(!current())return;
        if(result==null) {
            buttons.setItem(STATE,button(Items.BARRIER,"Фотокарты недоступны","Попробуйте ещё раз позже"));
        } else {
            photos=result;resolved=true;
            for(int i=0;i<photos.size();i++) {
                buttons.setItem(GRID[i],button(Items.MAP,photos.get(i).title(),"Печать всей картины · пустых карт: "+photos.get(i).count()));
            }
            buttons.setItem(STATE,button(Items.COMPASS,photos.isEmpty()?"Пока нет одобренных карт":"Выберите изображение",
                photos.isEmpty()?"Загрузите фото и дождитесь проверки":"Карту можно вставить в обычную рамку"));
        }
        broadcastChanges();
    }
    @Override public void clicked(int slot,int mouse,ContainerInput action,Player player){
        if(mouse!=0 || action!=ContainerInput.PICKUP || player!=owner || !current())return;
        if(slot==HELP){link(UPLOAD,"Открыть загрузку фотокарт");return;}
        if(slot==SUPPORT){link(CONTACT,"Открыть поддержку CopiMine");return;}
        if(!resolved||working)return;
        for(int i=0;i<photos.size();i++) if(slot==GRID[i]){

            long now=System.nanoTime();
            if(nextClickNanos!=0L&&now-nextClickNanos<0)return;
            nextClickNanos=now+350_000_000L;
            working=true;var chosen=photos.get(i);
            var uuid=owner.getUUID();
            if(!mod.fetch(owner,()->mod.service.project(uuid,chosen.id()),this::complete)){
                working=false;msg("Мастерская занята. Попробуйте через секунду.");
            }
            return;
        }
    }
    private void complete(PhotoService.Print job){
        working=false;
        if(!current())return;
        msg(PhotoPrinter.deliver(owner,job));
        if(job!=null)owner.closeContainer();
    }
    @Override public ItemStack quickMoveStack(Player player,int slot){return ItemStack.EMPTY;}
}
