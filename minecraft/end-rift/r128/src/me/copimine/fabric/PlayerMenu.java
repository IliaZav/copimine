package me.copimine.fabric;

import java.util.*;
import java.util.function.Predicate;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/** A player screen can request one explicitly typed action at its still-active, physically opened service. */
public final class PlayerMenu implements ModInitializer {
    public enum Service { BANK, SHOP, ELECTION, LAB }
    // These enum positions are wire identifiers in version 1. Do not reorder.
    public enum Page {
        BANK(Service.BANK), BANK_CASH(Service.BANK), BANK_TRANSFER(Service.BANK), BANK_HISTORY(Service.BANK),
        BANK_TOP(Service.BANK), BANK_RECEIPT(Service.BANK), BANK_NOTICE(Service.BANK),
        SHOP_ORDERS(Service.SHOP), SHOP_CATALOG(Service.SHOP), SHOP_RECEIPT(Service.SHOP), SHOP_NOTICE(Service.SHOP),
        ELECTION(Service.ELECTION), LAB_SELECT(Service.LAB), LAB_PLAY(Service.LAB), LAB_RESULT(Service.LAB);
        public final Service service;
        Page(Service service){this.service=service;}
        public static Page of(Panel p){return of(p.page(),p.lines());}
        public static Page of(String page,List<String> lines){
            return switch(page){
                case "bank"->BANK;case "cash"->BANK_CASH;case "confirm"->BANK_TRANSFER;
                case "bankHistory"->BANK_HISTORY;case "bankTop"->BANK_TOP;case "receipt","bankCashReceipt"->BANK_RECEIPT;
                case "orders","orderItems","shop"->SHOP_ORDERS;case "catalog"->SHOP_CATALOG;case "pickupReceipt"->SHOP_RECEIPT;
                case "vote"->ELECTION;case "recipes","recipesChanged"->LAB_SELECT;case "labPlay"->LAB_PLAY;case "lab"->LAB_RESULT;
                case "serviceNotice"->lines.isEmpty()?null:switch(lines.getFirst()){
                    case "bank"->BANK_NOTICE;case "shop"->SHOP_NOTICE;default->null;};
                default->null;
            };
        }
    }
    public sealed interface Args permits None,Amount,Transfer,Token,Text,Index,LabStart,LabStep {}
    public enum None implements Args { INSTANCE }
    public record Amount(long value) implements Args{
        public Amount{if(value<1||value>1_000_000L)throw bad();}
    }
    public record Transfer(String nick,long value) implements Args{
        public Transfer{
            if(nick==null||!ServiceUi.nickname(nick)||value<1||value>1_000_000_000L)throw bad();
        }
    }
    public record Token(UUID value) implements Args {public Token{Objects.requireNonNull(value);}}
    public record Text(String value) implements Args{
        public Text{
            if(value==null||value.isBlank()||value.length()>800||value.codePoints()
                .anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT||c=='§'))throw bad();
        }
    }
    public record Index(int value) implements Args{public Index{if(value<0||value>10000)throw bad();}}
    public record LabStart(List<Integer> slots,String revision) implements Args{
        public LabStart{
            slots=List.copyOf(slots);
            if(slots.size()<3||slots.size()>6||new HashSet<>(slots).size()!=slots.size()||
                slots.stream().anyMatch(i->i<0||i>35)||revision==null||!revision.matches("[1-9][0-9]{0,18}"))throw bad();
            try{Long.parseLong(revision);}catch(NumberFormatException e){throw bad();}
        }
    }
    public record LabStep(UUID token,int choice) implements Args{
        public LabStep{Objects.requireNonNull(token);if(choice<0||choice>3)throw bad();}
    }
    // These enum positions are wire identifiers in version 1. Append new actions only at the end.
    public enum Action {
        BANK_OPEN(None.class,Page.BANK_HISTORY,Page.BANK_TOP,Page.BANK_CASH,Page.BANK_TRANSFER,Page.BANK_RECEIPT,Page.BANK_NOTICE),
        BANK_HISTORY(None.class,Page.BANK,Page.BANK_HISTORY),
        BANK_TOP(None.class,Page.BANK,Page.BANK_TOP),
        BANK_DEPOSIT(None.class,Page.BANK),
        BANK_WITHDRAW(Amount.class,Page.BANK),
        BANK_DRAFT(Transfer.class,Page.BANK),
        BANK_CASH(Token.class,Page.BANK_CASH),
        BANK_CONFIRM(Token.class,Page.BANK_TRANSFER),
        SHOP_ORDERS(None.class,Page.SHOP_ORDERS,Page.SHOP_CATALOG,Page.SHOP_RECEIPT,Page.SHOP_NOTICE),
        SHOP_CATALOG(None.class,Page.SHOP_ORDERS,Page.SHOP_CATALOG,Page.SHOP_RECEIPT,Page.SHOP_NOTICE),
        SHOP_CLAIM(Text.class,Page.SHOP_ORDERS),
        ELECTION_OPEN(None.class,Page.ELECTION),
        ELECTION_BROWSE(Index.class,Page.ELECTION),
        ELECTION_APPLY(Text.class,Page.ELECTION),
        ELECTION_PROGRAM(Text.class,Page.ELECTION),
        ELECTION_BALLOT(Text.class,Page.ELECTION),
        ELECTION_WITHDRAW(None.class,Page.ELECTION),
        ELECTION_RESULTS(None.class,Page.ELECTION),
        LAB_OPEN(None.class,Page.LAB_SELECT,Page.LAB_PLAY,Page.LAB_RESULT),
        LAB_START(LabStart.class,Page.LAB_SELECT),
        LAB_REFRESH(None.class,Page.LAB_SELECT,Page.LAB_PLAY,Page.LAB_RESULT),
        LAB_STEP(LabStep.class,Page.LAB_PLAY),
        BANK_PICKUP(None.class,Page.BANK),
        SHOP_BUY(Text.class,Page.SHOP_CATALOG);
        final Class<? extends Args> type;
        final Set<Page> pages;
        Action(Class<? extends Args> type,Page... pages){this.type=type;this.pages=Set.of(pages);}
    }
    public static boolean permitted(Service service,Page page,Action action){
        return page!=null&&page.service==service&&action!=null&&action.pages.contains(page);
    }
    private static IllegalArgumentException bad(){return new IllegalArgumentException("Invalid service action");}
    private static <E> E read(E[] values,int code){if(code<0||code>=values.length)throw bad();return values[code];}
    public record Grant(UUID nonce,Page page) implements CustomPacketPayload{
        public static final Type<Grant> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","player_menu_grant_v1"));
        Grant(RegistryFriendlyByteBuf b){this(b.readUUID(),read(Page.values(),b.readVarInt()));}
        void write(RegistryFriendlyByteBuf b){b.writeUUID(nonce);b.writeVarInt(page.ordinal());}
        public Type<Grant> type(){return ID;}
    }
    public record Request(UUID nonce,Action action,Args args) implements CustomPacketPayload{
        public static final Type<Request> ID=new Type<>(Identifier.fromNamespaceAndPath("copimine","player_menu_action_v1"));
        public Request{
            if(nonce==null||action==null||!action.type.isInstance(args))throw bad();
            if(args instanceof Text t&&t.value.length()>textLimit(action))throw bad();
            if(action==Action.SHOP_CLAIM&&!ServiceUi.order(((Text)args).value))throw bad();
            if(action==Action.SHOP_BUY&&!((Text)args).value.matches("(AR|CM):[a-z0-9_]{1,96}"))throw bad();
            if(action==Action.ELECTION_BALLOT&&!((Text)args).value.matches("[0-9]+-[0-9]+-[a-f0-9-]{36}"))throw bad();
        }
        Request(RegistryFriendlyByteBuf b){this(b.readUUID(),read(Action.values(),b.readVarInt()),b);}
        private Request(UUID id,Action a,RegistryFriendlyByteBuf b){this(id,a,readArgs(a,b));}
        public Type<Request> type(){return ID;}
        void write(RegistryFriendlyByteBuf b){
            b.writeUUID(nonce);b.writeVarInt(action.ordinal());
            switch(args){
                case None ignored->{}
                case Amount a->b.writeVarLong(a.value);
                case Transfer a->{b.writeUtf(a.nick,16);b.writeVarLong(a.value);}
                case Token a->b.writeUUID(a.value);
                case Text a->b.writeUtf(a.value,textLimit(action));
                case Index a->b.writeVarInt(a.value);
                case LabStart a->{b.writeVarInt(a.slots.size());a.slots.forEach(b::writeVarInt);b.writeUtf(a.revision,19);}
                case LabStep a->{b.writeUUID(a.token);b.writeVarInt(a.choice);}
            }
        }
        private static int textLimit(Action a){return a==Action.SHOP_CLAIM?96:a==Action.SHOP_BUY?112:a==Action.ELECTION_BALLOT?80:800;}
        private static Args readArgs(Action a,RegistryFriendlyByteBuf b){
            return switch(a){
                case BANK_WITHDRAW->new Amount(b.readVarLong());
                case BANK_DRAFT->new Transfer(b.readUtf(16),b.readVarLong());
                case BANK_CASH,BANK_CONFIRM->new Token(b.readUUID());
                case SHOP_CLAIM,SHOP_BUY,ELECTION_APPLY,ELECTION_PROGRAM,ELECTION_BALLOT->new Text(b.readUtf(textLimit(a)));
                case ELECTION_BROWSE->new Index(b.readVarInt());
                case LAB_START->{
                    int size=b.readVarInt();
                    if(size<3||size>6)throw bad();
                    var slots=new ArrayList<Integer>(size);
                    for(int i=0;i<size;i++)slots.add(b.readVarInt());
                    yield new LabStart(slots,b.readUtf(19));
                }
                case LAB_STEP->new LabStep(b.readUUID(),b.readVarInt());
                default->None.INSTANCE;
            };
        }
    }

    private static final long IDLE_NS=75_000_000_000L,MAX_NS=300_000_000_000L;
    @FunctionalInterface public interface Handler{void handle(ServerPlayer p,Request action);}
    private static final EnumMap<Service,Handler> HANDLERS=new EnumMap<>(Service.class);
    private static final Map<UUID,Lease> LEASES=new HashMap<>();
    private static final class Lease{
        final UUID id=UUID.randomUUID();
        final ServerPlayer owner;
        final Service service;
        final ServerLevel level;
        final BlockPos pos;
        final Predicate<BlockState> support;
        final long opened;
        long touched;
        Grant view;
        Lease(ServerPlayer p,Service service,BlockPos pos,Predicate<BlockState> support,long now){
            owner=p;this.service=service;level=p.level();this.pos=pos.immutable();this.support=support;
            opened=touched=now;
        }
    }

    public static void register(Service service,Handler handler){
        if(HANDLERS.putIfAbsent(service,handler)!=null)throw new IllegalStateException("Duplicate shared service handler");
    }
    private static boolean live(Lease l,ServerPlayer p,long now){
        if(l==null||l.owner!=p||p.level()!=l.level||!p.isAlive()||p.isSpectator()||
            !AuthModule.isAuthenticated(p)||now-l.touched>=IDLE_NS||now-l.opened>=MAX_NS)return false;
        double reach=Math.min(8,p.blockInteractionRange()+.65);
        return p.getEyePosition().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(l.pos))<=reach*reach&&l.level.hasChunkAt(l.pos)
            &&l.support.test(l.level.getBlockState(l.pos));
    }
    public static boolean open(ServerPlayer p,Service service,BlockPos pos,Predicate<BlockState> support){
        if(!AuthModule.isAuthenticated(p))return false;
        if(!ServerPlayNetworking.canSend(p,Grant.ID)||!ServerPlayNetworking.canSend(p,Panel.Menu.ID)){
            p.sendSystemMessage(Component.literal("Для этого блока нужен актуальный клиент CopiMine. Обновите мод в сборке."));
            return false;
        }
        if(!HANDLERS.containsKey(service)){p.sendSystemMessage(Component.literal("Эта служба сейчас недоступна."));return false;}
        long now=System.nanoTime();
        var l=new Lease(p,service,pos,support,now);
        if(!live(l,p,now))return false;
        LEASES.put(p.getUUID(),l);
        return true;
    }
    public static BlockPos anchor(ServerPlayer p,Service service){
        var l=LEASES.get(p.getUUID());return live(l,p,System.nanoTime())&&l.service==service?l.pos:null;
    }
    public static UUID ticket(ServerPlayer p){
        var l=LEASES.get(p.getUUID());return live(l,p,System.nanoTime())?l.id:null;
    }
    public static boolean still(ServerPlayer p,UUID ticket){
        return Objects.equals(ticket(p),ticket);
    }
    static void beforePanel(ServerPlayer p,String page,List<String> lines){beforeView(p,Page.of(page,lines));}
    public static void beforeView(ServerPlayer p,Page page){
        if(page==null)return;
        long now=System.nanoTime();var l=LEASES.get(p.getUUID());
        if(!live(l,p,now)||l.service!=page.service||!ServerPlayNetworking.canSend(p,Grant.ID))return;
        l.view=new Grant(UUID.randomUUID(),page);
        ServerPlayNetworking.send(p,l.view);
    }
    private static void receive(ServerPlayer p,Request request){
        long now=System.nanoTime();var l=LEASES.get(p.getUUID());
        if(!live(l,p,now)){
            if(l!=null)LEASES.remove(p.getUUID(),l);
            return;
        }
        Grant v=l.view;
        if(v==null||!v.nonce.equals(request.nonce)||!permitted(l.service,v.page,request.action))return;
        Handler action=HANDLERS.get(l.service);
        if(action==null)return;
        l.view=null;
        l.touched=now;
        action.handle(p,request);
    }
    private static void revoke(ServerPlayer p){
        var l=LEASES.get(p.getUUID());
        if(l!=null&&l.owner==p)LEASES.remove(p.getUUID(),l);
    }
    @Override public void onInitialize(){
        PayloadTypeRegistry.clientboundPlay().register(Grant.ID,CustomPacketPayload.codec(Grant::write,Grant::new));
        PayloadTypeRegistry.serverboundPlay().register(Request.ID,CustomPacketPayload.codec(Request::write,Request::new));
        ServerPlayNetworking.registerGlobalReceiver(Request.ID,(packet,ctx)->receive(ctx.player(),packet));
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->revoke(handler.player));
        ServerEntityEvents.ENTITY_UNLOAD.register((entity,level)->{
            if(entity instanceof ServerPlayer p)revoke(p);
        });
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%20==0){
                long now=System.nanoTime();
                LEASES.values().removeIf(l->!live(l,l.owner,now));
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server->LEASES.clear());
    }
}
