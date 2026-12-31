package me.copimine.fabric.economy;

import java.io.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;
import me.copimine.fabric.Panel;
import me.copimine.fabric.PlayerMenu;
import me.copimine.fabric.ServiceUi;
import me.copimine.fabric.ServiceCatalogFrame;
import me.copimine.fabric.ServiceCatalogRules;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import static net.minecraft.commands.Commands.*;
import static me.copimine.fabric.economy.BankTransfers.*;

/**
 * PostgreSQL adapter for the existing cmv4 bank schema. All SQL runs on a
 * dedicated executor, never on the server tick. A missing driver or URL is a
 * hard, visible failure; the module never invents a fake balance.
 */
public final class EconomyModule implements DedicatedServerModInitializer {
    private static final Path DIR=FabricLoader.getInstance().getConfigDir().resolve("copimine");
    private static final Path CONFIG=DIR.resolve("economy.properties");
    static EconomyModule INSTANCE;
    private final ExecutorService worker=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(128),r->{
        var t=new Thread(r,"CopiMine-Economy");t.setDaemon(true);return t;});
    private record Database(String url,String user,String password){}
    private volatile Database pending,verified;
    private boolean isReady(){
        var database=verified;
        return database!=null && database==pending;
    }
    private record Account(UUID id,String name) {
        static Account snapshot(ServerPlayer p){return new Account(p.getUUID(),p.getName().getString());}
    }

    private final Set<UUID> joinGrantsChecked = ConcurrentHashMap.newKeySet();

    @Override public void onInitializeServer(){
        INSTANCE=this;
        PlayerMenu.register(PlayerMenu.Service.BANK,this::menuAction);
        PlayerMenu.register(PlayerMenu.Service.SHOP,this::menuAction);
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            drafts.remove(handler.player.getUUID());issues.remove(handler.player.getUUID());cash.remove(handler.player.getUUID());
            joinGrantsChecked.remove(handler.player.getUUID());
        });
        loadConfig();
        publish();
        EconomyApi.start(this);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(s->EconomyApi.close());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server->{
            int tick = server.getTickCount();
            if(tick%1200==0){
                issues.values().removeIf(d->d.expires()<System.nanoTime());
                drafts.values().removeIf(d->d.expires()<System.nanoTime());
                cash.values().removeIf(d->d.expires()<System.nanoTime());
                publish();
            }
            if(tick%60==0 && isReady()){
                for(ServerPlayer sp : server.getPlayerList().getPlayers()){
                    if(!joinGrantsChecked.contains(sp.getUUID())
                        && me.copimine.fabric.auth.AuthModule.isAuthenticated(sp)
                        && trading(sp)){
                        joinGrantsChecked.add(sp.getUUID());
                        deliverAutoJoinGrants(server, sp);
                    }
                }
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(s->worker.shutdown());
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmeco").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).executes(c->dashboard(c.getSource(),c.getSource().getPlayerOrException()));
            dispatcher.register(literal("cmshop").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).executes(c->catalog(c.getSource(),c.getSource().getPlayerOrException()))
                .then(literal("list").executes(c->shop(c.getSource(),c.getSource().getPlayerOrException(),false)))
                .then(literal("catalog").executes(c->catalog(c.getSource(),c.getSource().getPlayerOrException())))
                .then(literal("buy")
                    .then(argument("currency",net.minecraft.commands.arguments.StringArgument.word())
                        .then(argument("item",net.minecraft.commands.arguments.StringArgument.word())
                            .executes(c->buyInGame(c.getSource(),c.getSource().getPlayerOrException(),
                                net.minecraft.commands.arguments.StringArgument.getString(c,"currency"),
                                net.minecraft.commands.arguments.StringArgument.getString(c,"item"))))))
                .then(literal("claim").executes(c->shop(c.getSource(),c.getSource().getPlayerOrException(),true))
                    .then(argument("delivery",net.minecraft.commands.arguments.StringArgument.word())
                        .executes(c->shop(c.getSource(),c.getSource().getPlayerOrException(),true,
                            net.minecraft.commands.arguments.StringArgument.getString(c,"delivery"))))));
            root.then(literal("deposit").executes(c->deposit(c.getSource(),c.getSource().getPlayerOrException())));
            root.then(literal("withdraw").then(argument("amount",net.minecraft.commands.arguments.LongArgument.longArg(1,1000000))
                .executes(c->withdraw(c.getSource(),c.getSource().getPlayerOrException(),net.minecraft.commands.arguments.LongArgument.getLong(c,"amount")))));
            root.then(literal("cash").then(argument("token",net.minecraft.commands.arguments.StringArgument.word())
                .executes(c->acceptCash(c.getSource(),c.getSource().getPlayerOrException(),net.minecraft.commands.arguments.StringArgument.getString(c,"token")))));
            root.then(literal("confirm").then(argument("token",net.minecraft.commands.arguments.StringArgument.word())
                .executes(c->confirm(c.getSource(),c.getSource().getPlayerOrException(),
                    net.minecraft.commands.arguments.StringArgument.getString(c,"token")))));
            root.then(literal("balance").executes(c->balance(c.getSource(),c.getSource().getPlayerOrException()))
                .then(argument("player",EntityArgument.player()).executes(c->{
                    if(!c.getSource().permissions().hasPermission(Permissions.COMMANDS_ADMIN)){
                        c.getSource().sendFailure(Component.literal("Чужой баланс доступен только администратору"));return 0;
                    }
                    return balance(c.getSource(),EntityArgument.getPlayer(c,"player"));
                })));
            root.then(literal("pay").then(argument("player",EntityArgument.player())
                .then(argument("amount",net.minecraft.commands.arguments.LongArgument.longArg(1,1_000_000_000))
                    .executes(c->pay(c.getSource(),c.getSource().getPlayerOrException(),
                        EntityArgument.getPlayer(c,"player"),
                        net.minecraft.commands.arguments.LongArgument.getLong(c,"amount"))))));
            root.then(literal("payname").then(argument("name",net.minecraft.commands.arguments.StringArgument.word())
                .then(argument("amount",net.minecraft.commands.arguments.LongArgument.longArg(1,1_000_000_000))
                    .executes(c->payName(c.getSource(),c.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.StringArgument.getString(c,"name"),
                        net.minecraft.commands.arguments.LongArgument.getLong(c,"amount"))))));
            root.then(literal("payuuid").then(argument("uuid",net.minecraft.commands.arguments.StringArgument.word())
                .then(argument("amount",net.minecraft.commands.arguments.LongArgument.longArg(1,1_000_000_000))
                    .executes(c->payUuid(c.getSource(),c.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.StringArgument.getString(c,"uuid"),
                        net.minecraft.commands.arguments.LongArgument.getLong(c,"amount"))))));
            root.then(literal("history").executes(c->history(c.getSource(),
                c.getSource().getPlayerOrException())));
            root.then(literal("top").executes(c->top(c.getSource(),c.getSource().getPlayerOrException())));
            root.then(literal("reload").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .executes(c->{loadConfig();publish();c.getSource().sendSuccess(()->Component.literal(
                        pending!=null?"Проверяется подключение к банку":"Экономика отключена"),false);return 1;}));
            root.then(literal("approve").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .then(argument("token",net.minecraft.commands.arguments.StringArgument.word()).executes(c->
                    approve(c.getSource(),net.minecraft.commands.arguments.StringArgument.getString(c,"token")))));
            root.then(literal("admin").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).then(literal("credit").then(argument("player",EntityArgument.player())
                .then(argument("amount",net.minecraft.commands.arguments.LongArgument.longArg(1,1_000_000_000))
                    .then(literal("confirm").executes(c->admin(c.getSource(),EntityArgument.getPlayer(c,"player"),
                        net.minecraft.commands.arguments.LongArgument.getLong(c,"amount"),true))))))
                .then(literal("reconcile").executes(c->{
                    async(c.getSource(),()->{
                        var out=new StringBuilder("Сверка:");
                        try(var conn=open();var st=conn.prepareStatement(
                                "SELECT a.account_id,a.balance,"+
                                "(SELECT l.balance_after FROM cmv4_bank_ledger l WHERE l.account_id=a.account_id "+
                                "ORDER BY l.created_at DESC, l.tx_id DESC LIMIT 1) FROM cmv4_bank_accounts a "+
                                "WHERE a.status='ACTIVE' AND a.currency='AR' LIMIT 100")){
                            st.setQueryTimeout(10);
                            int bad=0;
                            try(var rs=st.executeQuery()){
                                while(rs.next()){
                                    long balance=rs.getLong(2);
                                    if(!rs.wasNull()&&rs.getObject(3)!=null&&rs.getLong(3)!=balance)bad++;
                                }
                            }
                            out.append(" проверено, расхождений ").append(bad);
                        }
                        return out.toString();
                    });
                    return 1;
                }))
                .then(literal("freeze").then(argument("player",EntityArgument.player())
                    .executes(c->freeze(c.getSource(),EntityArgument.getPlayer(c,"player"),true))))
                .then(literal("unfreeze").then(argument("player",EntityArgument.player())
                    .executes(c->freeze(c.getSource(),EntityArgument.getPlayer(c,"player"),false))))
                .then(literal("debit").then(argument("player",EntityArgument.player())
                    .then(argument("amount",net.minecraft.commands.arguments.LongArgument.longArg(1,1_000_000_000))
                        .then(literal("confirm").executes(c->admin(c.getSource(),EntityArgument.getPlayer(c,"player"),
                            -net.minecraft.commands.arguments.LongArgument.getLong(c,"amount"),false)))))));
            dispatcher.register(root);
        });
    }

    private void loadConfig(){
        pending=null;
        verified=null;
        try{
            if(Files.notExists(CONFIG)){
                Files.createDirectories(DIR);
                var p=new Properties();
                p.setProperty("enabled","false");
                p.setProperty("jdbcUrl","jdbc:postgresql://127.0.0.1:5432/copimine");
                p.setProperty("user","copimine");
                p.setProperty("password","");
                try(var out=Files.newOutputStream(CONFIG)){p.store(out,"CopiMine EconomyCore - keep credentials off git");}
            }
            var p=new Properties();
            try(var in=Files.newInputStream(CONFIG)){p.load(in);}
            if(!Boolean.parseBoolean(p.getProperty("enabled","false")))return;
            var next=new Database(p.getProperty("jdbcUrl",""),p.getProperty("user",""),p.getProperty("password",""));
            ensureDriver();
            pending=next;
            worker.execute(()->{
                try(var c=connect(next);var st=c.createStatement()){
                    try(var versions=st.executeQuery("SELECT count(*) FROM cmv4_schema_migrations WHERE version IN "+
                            "('20261217_018_platform_bank_safety','20261218_019_fabric_pickup')")){
                        if(!versions.next()||versions.getInt(1)!=2)
                            throw new SQLException("Bank migrations 018 and 019 are required","CM004");
                    }
                    st.executeQuery("SELECT a.account_id,l.tx_id FROM cmv4_bank_accounts a LEFT JOIN cmv4_bank_ledger l ON l.account_id=a.account_id LIMIT 0").close();
                    st.executeQuery("SELECT serial FROM cmv4_ar_notes LIMIT 0").close();
                    st.executeQuery("SELECT item_id FROM artifact_items_catalog LIMIT 0").close();
                    Delivery.queue(c,"00000000-0000-0000-0000-000000000000",false);
                    // Do not generate or replace a local key for an unverified bank.
                    if(pending!=next)return;
                    ArNote.load(DIR.resolve("ar.key"));
                    if(pending!=next)return;
                    verified=next;
                    if(isReady()){
                        System.out.println("COPIMINE_ECONOMY_READY");
                        publish();
                    }
                }catch(SQLException|IOException bad){
                    if(pending==next)System.err.println("Bank unavailable "+
                            (bad instanceof SQLException sql?"SQLState="+sql.getSQLState():"AR key not readable"));
                }
            });
        }catch(IOException|RejectedExecutionException e){pending=null;System.err.println("Bank configuration unavailable: "+e.getClass().getSimpleName());}
    }
    private void ensureDriver() throws IOException {
        try{Class.forName("org.postgresql.Driver");return;}catch(ClassNotFoundException ignored){}
        Path lib=DIR.resolve("libs/postgresql-42.7.5.jar");
        if(Files.notExists(lib)){
            try(var in=EconomyModule.class.getResourceAsStream("/META-INF/copimine-libs/postgresql.jar")){
                if(in==null)throw new IOException("PostgreSQL driver missing");
                Files.createDirectories(lib.getParent());
                Files.copy(in,lib,StandardCopyOption.REPLACE_EXISTING);
            }
        }
        try{
            var loader=new URLClassLoader(new URL[]{lib.toUri().toURL()},EconomyModule.class.getClassLoader());
            var driver=(Driver)Class.forName("org.postgresql.Driver",true,loader).getDeclaredConstructor().newInstance();
            DriverManager.registerDriver(new DriverShim(driver));
        }catch(Exception e){throw new IOException("Cannot load PostgreSQL driver",e);}
    }
    Connection open() throws SQLException {
        var database=verified;
        if(database==null || database!=pending)
            throw new SQLException("Экономика не готова: config/copimine/economy.properties");
        return connect(database);
    }
    private static Connection connect(Database database)throws SQLException{
        var options=new Properties();
        options.setProperty("user",database.user());options.setProperty("password",database.password());
        options.setProperty("currentSchema","copimine");
        options.setProperty("connectTimeout","4");options.setProperty("socketTimeout","12");
        options.setProperty("options","-c lock_timeout=3000 -c statement_timeout=8000");
        return DriverManager.getConnection(database.url(),options);
    }
    static long balanceOf(UUID id)throws SQLException{
        try(var c=INSTANCE.open()){
            return scalar(c,"SELECT COALESCE(balance,0) FROM cmv4_bank_accounts WHERE account_id=? AND currency='AR' AND account_type='PLAYER' AND status IN ('ACTIVE','FROZEN')",account(id));
        }
    }
    static List<Map<String,Object>> historyOf(UUID id,int limit)throws SQLException{
        var out=new ArrayList<Map<String,Object>>();
        try(var c=INSTANCE.open();var st=c.prepareStatement(
                "SELECT tx_id,tx_type,amount,balance_after,counterparty_account_id,created_at,details "+
                "FROM cmv4_bank_ledger WHERE account_id=? ORDER BY created_at DESC LIMIT ?")){
            st.setString(1,account(id));st.setInt(2,Math.max(1,Math.min(limit,200)));
            try(var rs=st.executeQuery()){
                while(rs.next())out.add(Map.of(
                        "txId",rs.getString(1),"type",rs.getString(2),"amount",rs.getLong(3),
                        "balanceAfter",rs.getLong(4),"counterparty",rs.getString(5)==null?"":rs.getString(5),
                        "createdAt",rs.getLong(6),"details",rs.getString(7)==null?"":rs.getString(7)));
            }
        }
        return out;
    }
    static Map<String,Object> transferApi(UUID from,String fromName,UUID to,String toName,long amount,String key)throws SQLException{
        var safe=key==null?"":key.trim();
        if(!safe.matches("[A-Za-z0-9._:-]{8,96}"))throw new IllegalArgumentException("invalid idempotency key");
        try(var c=INSTANCE.open()){
            c.setAutoCommit(false);
            var receipt=BankTransfers.execute(c,from,fromName,to,toName,amount,"api-transfer:"+safe,"api transfer");
            c.commit();
            INSTANCE.publish();
            return receipt;
        }
    }
    /** Native actions must never translate to command text. All existing ledger guards still run. */
    private void menuAction(ServerPlayer p,PlayerMenu.Request request){
        var src=p.createCommandSourceStack();
        switch(request.action()){
            case BANK_DEPOSIT,BANK_WITHDRAW,BANK_CASH,BANK_PICKUP,BANK_DRAFT,BANK_CONFIRM->{
                if(!trading(p)){uiFailure(src,"bank","Доступно в выживании вне боя");return;}
            }
            default->{}
        }
        switch(request.action()){
            case BANK_OPEN->dashboard(src,p);
            case BANK_HISTORY->history(src,p);
            case BANK_TOP->top(src,p);
            case BANK_DEPOSIT->deposit(src,p);
            case BANK_WITHDRAW->withdraw(src,p,((PlayerMenu.Amount)request.args()).value());
            case BANK_CASH->acceptCash(src,p,((PlayerMenu.Token)request.args()).value().toString());
            case BANK_PICKUP->pickup(src,p,true,"",true);
            case BANK_DRAFT->{
                var a=(PlayerMenu.Transfer)request.args();
                payName(src,p,a.nick(),a.value());
            }
            case BANK_CONFIRM->confirm(src,p,((PlayerMenu.Token)request.args()).value().toString());
            case SHOP_ORDERS->shop(src,p,false);
            case SHOP_CATALOG->catalog(src,p);
            case SHOP_CLAIM->shop(src,p,true,((PlayerMenu.Text)request.args()).value());
            case SHOP_BUY->buyAction(src,p,((PlayerMenu.Text)request.args()).value());
            default->throw new IllegalArgumentException("Unregistered economy action");
        }
    }
    public static void openShop(ServerPlayer p){
        if(INSTANCE==null||!INSTANCE.isReady()){Panel.show(p,"offline","Лавка временно недоступна");return;}
        if(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,ServiceCatalogFrame.ID)){
            INSTANCE.catalog(p.createCommandSourceStack(),p);
        }else{
            shop(p.createCommandSourceStack(),p,false);
        }
    }
    /** Opens the bank from a physical bank terminal. */
    public static void openBank(ServerPlayer p){
        if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return;
        if(INSTANCE==null){Panel.show(p,"offline","Банк ещё не инициализирован");return;}
        INSTANCE.dashboard(p.createCommandSourceStack(),p);
    }
    public static boolean ready(){return INSTANCE!=null&&INSTANCE.isReady();}
    private void publish(){
        if(!isReady()){me.copimine.fabric.PublicFeed.publish("bank",Map.of("available",false,"currency","AR"));
            me.copimine.fabric.PublicFeed.publish("economy/leaderboard",List.of());return;}
        try{worker.execute(()->{
            try(var c=open();var stats=c.prepareStatement("SELECT count(*),coalesce(sum(amount),0) FROM cmv4_bank_transfers WHERE currency='AR' AND status='COMMITTED' AND created_at>=?")){
                stats.setLong(1,System.currentTimeMillis()-86400000L);
                stats.setQueryTimeout(5);
                String supply;
                try(var amounts=c.prepareStatement("SELECT coalesce(sum(balance),0) FROM cmv4_bank_accounts WHERE currency='AR' AND account_type='PLAYER' AND status IN ('ACTIVE','FROZEN')");
                    var result=amounts.executeQuery()){result.next();supply=result.getString(1);}
                try(var r=stats.executeQuery()){
                    r.next();me.copimine.fabric.PublicFeed.publish("bank",Map.of("available",true,"currency","AR",
                        "playerSupply",supply,"transfers24h",r.getLong(1),"volume24h",r.getString(2)));
                }
                try(var st=c.prepareStatement("SELECT owner_name,balance FROM cmv4_bank_accounts WHERE status='ACTIVE' AND account_type='PLAYER' AND currency='AR' ORDER BY balance DESC LIMIT 10")){
                    st.setQueryTimeout(5);
                    var top=new ArrayList<Map<String,Object>>();
                    try(var r=st.executeQuery()){
                        while(r.next())top.add(Map.of("name",r.getString(1),"balance",r.getLong(2)));
                    }
                    me.copimine.fabric.PublicFeed.publish("economy/leaderboard",top);
                }
            }catch(SQLException e){me.copimine.fabric.PublicFeed.publish("bank",Map.of("available",false,"currency","AR"));}
        });}catch(RejectedExecutionException ignored){}
    }
    private int dashboard(CommandSourceStack src,ServerPlayer p){
        if(!isReady()){me.copimine.fabric.Panel.show(p,"offline","Банк временно недоступен");return 0;}
        var owner=Account.snapshot(p);var ticket=PlayerMenu.ticket(p);
        long inventoryAr=arInInventory(p);
        async(src,()->{
            var lines=new ArrayList<String>();
            try(var c=open()){
                c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                c.setReadOnly(true);c.setAutoCommit(false);
                try(var st=c.prepareStatement("SELECT balance,status FROM cmv4_bank_accounts WHERE account_id=? AND owner_uuid=? AND account_type='PLAYER' AND currency='AR'")){
                    st.setString(1,account(owner.id()));st.setString(2,owner.id().toString());
                    try(var rs=st.executeQuery()){
                        lines.add(!rs.next()?"0 AR":rs.getLong(1)+" AR"+("ACTIVE".equals(rs.getString(2))?"":" • заморожен"));
                    }
                }
                lines.add("Купюры в инвентаре • "+inventoryAr+" AR");
                lines.add(Long.toString(scalar(c,
                        "SELECT COUNT(*) FROM cmv4_ar_notes WHERE holder=? AND status='READY'",owner.id().toString())));
                long cmBal = cmBalanceOf(c, owner.id());
                lines.add("CM:"+cmBal);
                lines.addAll(historyLines(c,owner.id(),10,false));
                c.commit();
            }
            pushView(src,p,ticket,()->Panel.show(p,"bank",lines.toArray(String[]::new)));
            return "";
        },"bank");return 1;
    }
    private int balance(CommandSourceStack src,ServerPlayer player){
        var target=Account.snapshot(player);
        async(src,()->{
            try(var c=open()){
                long value=scalar(c,"SELECT COALESCE(balance,0) FROM cmv4_bank_accounts WHERE account_id=? AND currency='AR' AND account_type='PLAYER' AND status IN ('ACTIVE','FROZEN')",
                        account(target.id()));
                return target.name()+": "+value+" AR";
            }
        });
        return 1;
    }
    private static long arInInventory(ServerPlayer p){
        long total=0;
        var seen=new HashSet<String>();
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            var note=ArNote.read(p.getInventory().getItem(i));
            if(note!=null && seen.add(note.serial()))total+=note.amount();
        }
        return total;
    }
    public static boolean depositHand(ServerPlayer p){
        if(INSTANCE==null || ArNote.read(p.getMainHandItem())==null)return false;
        INSTANCE.deposit(p.createCommandSourceStack(),p);
        return true;
    }
    private int pay(CommandSourceStack src,ServerPlayer sender,ServerPlayer recipient,long amount){
        if(!isReady() || sender==recipient || amount<1 || amount>1_000_000_000L){
            src.sendFailure(Component.literal(!isReady()?"Банк недоступен":"Проверьте получателя и сумму"));return 0;
        }
        draft(src,sender,Account.snapshot(recipient),amount);
        return 1;
    }
    private record Draft(Account to,long amount,String token,long expires){}
    private final Map<UUID,Draft> drafts=new HashMap<>();
    private int payName(CommandSourceStack src,ServerPlayer sender,String name,long amount){
        if(!isReady()||amount<1||amount>1_000_000_000L||sender.getName().getString().equalsIgnoreCase(name)){
            return uiFailure(src,"bank",!isReady()?"Банк недоступен":"Проверьте получателя и сумму");
        }
        var server=src.getServer();
        var ticket=PlayerMenu.ticket(sender);
        var online=server.getPlayerList().getPlayerByName(name);
        if(online!=null)return pay(src,sender,online,amount);
        try{worker.submit(()->{
            try(var c=open();var st=c.prepareStatement("SELECT uuid,name FROM cmv4_players WHERE lower(name)=lower(?) LIMIT 2")){
                st.setString(1,name);
                try(var rs=st.executeQuery()){
                    if(!rs.next()){pushView(src,sender,ticket,()->uiFailure(src,"bank","Игрок не найден"));return;}
                    var target=new Account(UUID.fromString(rs.getString(1)),rs.getString(2));
                    if(rs.next()){pushView(src,sender,ticket,()->uiFailure(src,"bank","Несколько игроков с таким именем. Уточните точный ник у администратора."));return;}
                    pushView(src,sender,ticket,()->draft(src,sender,target,amount));
                }
            }catch(Exception e){pushView(src,sender,ticket,()->uiFailure(src,"bank","Не удалось найти получателя. Проверьте ник или повторите позже."));}
        });}catch(RejectedExecutionException full){uiFailure(src,"bank","Очередь операций занята");}
        return 1;
    }
    private int payUuid(CommandSourceStack src,ServerPlayer sender,String text,long amount){
        final UUID id;
        try{id=UUID.fromString(text);}catch(IllegalArgumentException e){src.sendFailure(Component.literal("Некорректный UUID"));return 0;}
        if(!isReady()||amount<1||amount>1_000_000_000L||sender.getUUID().equals(id)){
            src.sendFailure(Component.literal(!isReady()?"Банк недоступен":"Проверьте получателя и сумму"));return 0;
        }
        var server=src.getServer();
        try{worker.submit(()->{
            try(var c=open();var st=c.prepareStatement("SELECT name FROM cmv4_players WHERE uuid=? LIMIT 1")){
                st.setString(1,id.toString());
                try(var rs=st.executeQuery()){
                    if(!rs.next()){server.execute(()->src.sendFailure(Component.literal("Игрок не найден")));return;}
                    String name=rs.getString(1);
                    server.execute(()->draft(src,sender,new Account(id,name),amount));
                }
            }catch(Exception e){server.execute(()->src.sendFailure(Component.literal("База недоступна")));}
        });}catch(RejectedExecutionException full){src.sendFailure(Component.literal("Очередь операций занята"));}
        return 1;
    }
    private void draft(CommandSourceStack src,ServerPlayer sender,Account recipient,long amount){
        if(src.getServer().getPlayerList().getPlayer(sender.getUUID())!=sender)return;
        if(recipient.id().equals(sender.getUUID())){src.sendFailure(Component.literal("Нельзя перевести самому себе"));return;}
        var d=new Draft(recipient,amount,UUID.randomUUID().toString(),System.nanoTime()+30_000_000_000L);
        drafts.put(sender.getUUID(),d);
        me.copimine.fabric.Panel.show(sender,"confirm",d.to().name(),""+amount,d.token());
    }
    private int confirm(CommandSourceStack src,ServerPlayer sender,String token){
        var d=drafts.get(sender.getUUID());
        if(d==null || !d.token().equals(token) || System.nanoTime()>d.expires()){
            return uiFailure(src,"bank","Запрос устарел или уже обработан");
        }
        var from=Account.snapshot(sender);var ticket=PlayerMenu.ticket(sender);
        var to=d.to();long amount=d.amount();var server=src.getServer();
        boolean queued=async(src,()->{
            String idem="transfer:"+d.token();
            try(var c=open()){
                c.setAutoCommit(false);
                try{
                    BankTransfers.execute(c,from.id(),from.name(),to.id(),to.name(),amount,idem,"minecraft transfer");
                }catch(SQLException rejected){
                    if("CM002".equals(rejected.getSQLState()))return "Недостаточно средств";
                    if("CM003".equals(rejected.getSQLState()))return "Счёт отправителя или получателя заморожен";
                    throw rejected;
                }
                c.commit();publish();
                me.copimine.fabric.PublicFeed.publishEvent("bank.transfer.completed",Map.of(
                        "from",from.id().toString(),"to",to.id().toString(),"amount",amount,"currency","AR"));
                server.execute(()->{
                    if(server.getPlayerList().getPlayer(from.id())==sender){
                        if(PlayerMenu.still(sender,ticket))Panel.show(sender,"receipt",idem,to.name(),""+amount);
                        src.sendSuccess(()->Component.literal("Переведено "+amount+" AR игроку "+to.name()),false);
                    }
                });
                return "";
            }
        },"bank");
        if(queued)drafts.remove(sender.getUUID(),d);
        return queued?1:0;
    }
    private int freeze(CommandSourceStack src,ServerPlayer player,boolean freeze){
        if(!src.permissions().hasPermission(Permissions.COMMANDS_ADMIN))return 0;
        var target=Account.snapshot(player);
        var administrator=src.getEntity()==null?"console":src.getEntity().getUUID().toString();
        async(src,()->{
            try(var c=open()){
                c.setAutoCommit(false);
                String a=account(target.id());
                try(var st=c.prepareStatement("UPDATE cmv4_bank_accounts SET status=?,version=version+1,updated_at=? WHERE account_id=? AND owner_uuid=? AND account_type='PLAYER' AND currency='AR' AND status=?")){
                    st.setString(4,target.id().toString());st.setString(5,freeze?"ACTIVE":"FROZEN");
                    st.setString(1,freeze?"FROZEN":"ACTIVE");st.setLong(2,System.currentTimeMillis());st.setString(3,a);
                    if(st.executeUpdate()!=1){c.rollback();return "Нет подходящего счёта или статус уже изменён";}
                }
                audit(c,administrator,freeze?"ACCOUNT_FROZEN":"ACCOUNT_UNFROZEN",a,0,a);
                c.commit();publish();
                return (freeze?"Счёт заблокирован: ":"Счёт разблокирован: ")+target.name();
            }
        });
        return 1;
    }
    private record Cash(String token,long value,long expires){}
    private final Map<UUID,Cash> cash=new HashMap<>();
    private boolean trading(ServerPlayer p){
        return p.isAlive() && !p.isCreative() && !p.isSpectator()
            && me.copimine.fabric.auth.AuthModule.isAuthenticated(p)
            && !me.copimine.fabric.event.RiftService.get().participant(p);
    }
    private int withdraw(CommandSourceStack src,ServerPlayer p,long value){
        if(!isReady())return uiFailure(src,"bank","Банк недоступен");
        if(!trading(p))return uiFailure(src,"bank","Доступно в выживании вне боя");
        var d=new Cash(UUID.randomUUID().toString(),value,System.nanoTime()+TimeUnit.SECONDS.toNanos(45));
        cash.put(p.getUUID(),d);
        Panel.show(p,"cash",value+" AR",d.token());
        return 1;
    }
    private int acceptCash(CommandSourceStack src,ServerPlayer p,String token){
        var d=cash.get(p.getUUID());
        if(!trading(p))return uiFailure(src,"bank","Доступно в выживании вне боя");
        if(d==null||!token.equals(d.token())||d.expires()<System.nanoTime())return uiFailure(src,"bank","Запрос на снятие истёк");
        if(p.getInventory().getFreeSlot()<0){
            cash.remove(p.getUUID(),d);
            return uiFailure(src,"bank","Освободите слот в инвентаре. АР не списаны.");
        }
        var owner=Account.snapshot(p);
        var ticket=PlayerMenu.ticket(p);
        boolean fromTerminal=PlayerMenu.anchor(p,PlayerMenu.Service.BANK)!=null;
        boolean queued=async(src,()->{
            try(var c=open()){
                c.setAutoCommit(false);
                var a=account(owner.id());
                long before=lock(c,a);
                if(before<d.value()){c.rollback();return "Недостаточно AR";}
                long now=System.currentTimeMillis(),after=before-d.value();
                update(c,a,after,now);
                try(var st=c.prepareStatement("INSERT INTO cmv4_ar_notes VALUES(?,?,?,?,'READY')")){
                    st.setString(1,d.token());st.setString(2,owner.id().toString());
                    st.setLong(3,d.value());st.setLong(4,now);st.executeUpdate();
                }
                String tx="cash:"+token;
                insertLedger(c,tx,a,"",owner.id().toString(),"WITHDRAW",d.value(),after,tx,owner.name(),"AR",now);
                audit(c,owner.name(),"WITHDRAW",a,-d.value(),tx);
                c.commit();publish();
                if(fromTerminal)push(src,p,()->{
                    if(PlayerMenu.still(p,ticket)&&trading(p))
                        pickup(src,p,true,d.token(),true);
                    else p.sendSystemMessage(Component.literal("Купюра готова. Заберите её у банковского терминала."));
                });
                return fromTerminal?"":"Снято "+d.value()+" АР. Купюра ждёт в банковском терминале.";
            }
        },"bank");
        if(queued)cash.remove(p.getUUID(),d);
        return queued?1:0;
    }
    private int deposit(CommandSourceStack src,ServerPlayer p){
        if(!isReady())return uiFailure(src,"bank","Банк недоступен");
        if(!trading(p))return uiFailure(src,"bank","Доступно в выживании вне боя");
        var note=ArNote.read(p.getMainHandItem());
        if(note==null)return uiFailure(src,"bank","Возьмите АР в основную руку. Добывайте алмазную руду «Шёлковым касанием». Shift не нужен.");
        var server=src.getServer();var owner=Account.snapshot(p);var ticket=PlayerMenu.ticket(p);
        async(src,()->{
            try(var c=open()){
                c.setAutoCommit(false);
                var a=account(owner.id());
                ensureAccount(c,a,owner);
                long before=lock(c,a),now=System.currentTimeMillis();
                long after=Math.addExact(before,note.amount());
                if(!ArLedger.redeem(c,note.serial(),owner.id().toString(),note.amount(),now)){
                    c.rollback();return "Этот номер уже погашен или ещё не выдан";
                }
                String tx="deposit:"+note.serial();
                update(c,a,after,now);
                insertLedger(c,tx,a,"",owner.id().toString(),"DEPOSIT",note.amount(),after,tx,owner.name(),"AR",now);
                audit(c,owner.name(),"DEPOSIT",a,note.amount(),tx);
                c.commit();publish();
                server.execute(()->{
                    if(server.getPlayerList().getPlayer(owner.id())!=p)return;
                    for(int i=0;i<p.getInventory().getContainerSize();i++){
                        var stack=p.getInventory().getItem(i);
                        if(note.equals(ArNote.read(stack))){stack.shrink(1);break;}
                    }
                    p.containerMenu.broadcastChanges();
                    if(PlayerMenu.still(p,ticket))dashboard(src,p);
                });
                push(src,p,()->src.sendSuccess(()->Component.literal("Зачислено "+note.amount()+" AR. На счёте "+after+" AR"),false));
                return "";
            }
        },"bank");return 1;
    }
    public static int shop(CommandSourceStack src,ServerPlayer p,boolean claim){
        return shop(src,p,claim,"");
    }
    public static int shop(CommandSourceStack src,ServerPlayer p,boolean claim,String delivery){
        if(INSTANCE==null||!INSTANCE.isReady())return uiFailure(src,"shop","Лавка сейчас недоступна");
        if(!INSTANCE.trading(p))return uiFailure(src,"shop","Лавка доступна в выживании вне ивента");
        if(!delivery.isEmpty()&&!ServiceUi.order(delivery))return uiFailure(src,"shop","Некорректный номер выдачи");
        return INSTANCE.pickup(src,p,claim,delivery);
    }
    private int catalog(CommandSourceStack src,ServerPlayer p){
        if(!isReady())return uiFailure(src,"shop","Каталог сейчас недоступен");
        if(!trading(p))return uiFailure(src,"shop","Лавка доступна в выживании вне ивента");
        if(!net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,ServiceCatalogFrame.ID)){
            src.sendSuccess(()->Component.literal("Каталог AR и CM на сайте: https://copimine.ru/#shop"),false);
            return 1;
        }
        var owner=Account.snapshot(p);
        var ticket=PlayerMenu.ticket(p);
        return async(src,()->{
            var entries=new ArrayList<ServiceCatalogFrame.Entry>();
            for(var row:ShopModule.catalogJson()){
                String id=(String)row.get("id"),label=(String)row.get("name"),cur=(String)row.getOrDefault("currency","AR");
                long price=((Number)row.get("price")).longValue();
                if(id!=null&&price>=0&&ServiceCatalogRules.itemId(id))
                    entries.add(new ServiceCatalogFrame.Entry(id,label,price,cur));
            }
            long arBal=0L, cmBal=0L;
            int pendingCnt=0;
            try(var c=open()){
                arBal=scalar(c,"SELECT COALESCE(balance,0) FROM cmv4_bank_accounts WHERE account_id=? AND currency='AR' AND account_type='PLAYER' AND status IN ('ACTIVE','FROZEN')",account(owner.id()));
                cmBal=cmBalanceOf(c,owner.id());
                pendingCnt=Delivery.queue(c,owner.id().toString(),false).size();
            }
            var frame=new ServiceCatalogFrame(entries,arBal,cmBal,pendingCnt);
            pushView(src,p,ticket,()->{
                if(trading(p)&&net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,ServiceCatalogFrame.ID)){
                    PlayerMenu.beforeView(p,PlayerMenu.Page.SHOP_CATALOG);
                    net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p,frame);
                }
            });
            return "";
        },"shop")?1:0;
    }

    private int buyAction(CommandSourceStack src,ServerPlayer p,String spec){
        if(spec==null||!spec.contains(":"))return uiFailure(src,"shop","Некорректный товар");
        int idx=spec.indexOf(':');
        return buyInGame(src,p,spec.substring(0,idx),spec.substring(idx+1));
    }

    /** Atomic in-game purchase in Lavka for BOTH AR and CM currencies, shared with copimine.ru PostgreSQL. */
    public int buyInGame(CommandSourceStack src,ServerPlayer p,String rawCurrency,String itemId){
        if(!isReady())return uiFailure(src,"shop","Лавка сейчас недоступна");
        if(!trading(p))return uiFailure(src,"shop","Покупка доступна в выживании вне ивента");
        String currency="CM".equalsIgnoreCase(rawCurrency)?"CM":"AR";
        if(itemId==null||!ServiceCatalogRules.itemId(itemId))return uiFailure(src,"shop","Неизвестный идентификатор товара");
        if(Delivery.resolveItemStack(itemId,1).isEmpty())return uiFailure(src,"shop","Этот предмет не поддерживается сервером");
        var owner=Account.snapshot(p);
        var ticket=PlayerMenu.ticket(p);
        var server=src.getServer();
        return async(src,()->{
            String createdReceipt;
            String boughtLabel;
            long spent;
            try(var c=open()){
                c.setAutoCommit(false);
                // Serialize per-player purchases cleanly via PostgreSQL advisory lock
                try(var lk=c.prepareStatement("SELECT pg_advisory_xact_lock(hashtext(?))")){
                    lk.setString(1,"ig-shop:"+owner.id()+":"+currency+":"+itemId);
                    lk.execute();
                }
                long now=System.currentTimeMillis();
                if("AR".equals(currency)){
                    String displayName;
                    long price;
                    int perPlayerLimit, supplyLimit;
                    try(var st=c.prepareStatement("SELECT display_name,price_ar,per_player_limit,supply_limit FROM artifact_items_catalog WHERE item_id=? AND enabled IS TRUE")){
                        st.setString(1,itemId);
                        try(var rs=st.executeQuery()){
                            if(!rs.next()){c.rollback();return "Товар недоступен в витрине AR.";}
                            displayName=rs.getString(1);
                            price=rs.getLong(2);
                            perPlayerLimit=rs.getInt(3);
                            supplyLimit=rs.getInt(4);
                        }
                    }
                    if(price<=0){c.rollback();return "Для этого товара не задана цена AR.";}
                    if(perPlayerLimit>0){
                        long owned=countPair(c,"SELECT COUNT(*) FROM artifact_purchases WHERE player_uuid=? AND item_id=? AND status IN ('PENDING_DELIVERY','DELIVERING','DELIVERED','ACTIVE')",owner.id().toString(),itemId);
                        if(owned>=perPlayerLimit){c.rollback();return "Достигнут лимит покупок этого предмета ("+perPlayerLimit+" шт.).";}
                    }
                    if(supplyLimit>0){
                        long sold=scalar(c,"SELECT COUNT(*) FROM artifact_purchases WHERE item_id=? AND status IN ('PENDING_DELIVERY','DELIVERING','DELIVERED','ACTIVE')",itemId);
                        if(sold>=supplyLimit){c.rollback();return "Весь тираж этого предмета уже раскуплен.";}
                    }
                    String acc=account(owner.id());
                    ensureAccount(c,acc,owner);
                    long before=lock(c,acc);
                    if(before<price){c.rollback();return "Недостаточно AR (нужно "+price+" AR, на счёте "+before+" AR).";}
                    long after=before-price;
                    update(c,acc,after,now);
                    String uid=UUID.randomUUID().toString();
                    String txId="ig-ar-tx-"+uid.substring(0,12);
                    String purId="ig-ar-pur-"+uid.substring(0,12);
                    String delId="ig-ar-del-"+uid.substring(0,12);
                    String uniqueId="ig-ar-item-"+uid.substring(0,12);
                    insertLedger(c,txId,acc,"",owner.id().toString(),"AR_SHOP_PURCHASE",price,after,txId,owner.name(),"in-game lavka "+itemId,now);
                    audit(c,owner.name(),"AR_SHOP_PURCHASE",acc,-price,"lavka:"+itemId+" "+before+"->"+after);
                    try(var st=c.prepareStatement("INSERT INTO artifact_purchases(purchase_id,unique_item_id,player_uuid,player_name,item_id,shop_id,price_ar,bank_tx_id,idempotency_key,status,delivery_mode,created_at,updated_at) VALUES(?,?,?,?,?,'ingame-lavka',?,?,?,'PENDING_DELIVERY','PENDING',?,?)")){
                        st.setString(1,purId);st.setString(2,uniqueId);st.setString(3,owner.id().toString());st.setString(4,owner.name());
                        st.setString(5,itemId);st.setLong(6,price);st.setString(7,txId);st.setString(8,purId);st.setLong(9,now);st.setLong(10,now);
                        st.executeUpdate();
                    }
                    try(var st=c.prepareStatement("INSERT INTO artifact_item_instances(unique_item_id,item_id,owner_uuid,purchase_id,status,repaired_count,created_at,updated_at) VALUES(?,?,?,?,'PENDING_DELIVERY',0,?,?)")){
                        st.setString(1,uniqueId);st.setString(2,itemId);st.setString(3,owner.id().toString());st.setString(4,purId);st.setLong(5,now);st.setLong(6,now);
                        st.executeUpdate();
                    }
                    try(var st=c.prepareStatement("INSERT INTO artifact_pending_deliveries(delivery_id,purchase_id,unique_item_id,player_uuid,item_id,status,created_at,updated_at) VALUES(?,?,?,?,?,'PENDING',?,?)")){
                        st.setString(1,delId);st.setString(2,purId);st.setString(3,uniqueId);st.setString(4,owner.id().toString());st.setString(5,itemId);st.setLong(6,now);st.setLong(7,now);
                        st.executeUpdate();
                    }
                    c.commit();
                    publish();
                    createdReceipt=delId;
                    boughtLabel=ServiceCatalogRules.plainLabel(displayName==null?itemId:displayName.replaceAll("(?i)[&§][0-9a-fk-or]",""),120);
                    spent=price;
                }else{
                    var cmOpt=ShopModule.findCmItem(itemId);
                    if(cmOpt.isEmpty()){c.rollback();return "Товар недоступен в витрине CM.";}
                    var cmItem=cmOpt.get();
                    long activeClaims=countPair(c,"SELECT COUNT(*) FROM donation_item_claims WHERE player_uuid=? AND item_id=? AND status IN ('UNCLAIMED','CLAIMING')",owner.id().toString(),itemId);
                    if(activeClaims>0){c.rollback();return "Этот CM-предмет уже ждёт выдачи во вкладке «Выдача».";}
                    ensureDonationAccount(c,owner.id(),owner.name(),now);
                    long before;
                    try(var st=c.prepareStatement("SELECT COALESCE(balance,0) FROM donation_accounts WHERE player_uuid=? FOR UPDATE")){
                        st.setString(1,owner.id().toString());
                        try(var rs=st.executeQuery()){before=rs.next()?rs.getLong(1):0L;}
                    }
                    if(before<cmItem.price()){c.rollback();return "Недостаточно CM (нужно "+cmItem.price()+" CM, на счёте "+before+" CM).";}
                    long after=before-cmItem.price();
                    String uid=UUID.randomUUID().toString();
                    String ledId="ig-cm-led-"+uid.substring(0,12);
                    String purId="ig-cm-pur-"+uid.substring(0,12);
                    String clmId="ig-cm-clm-"+uid.substring(0,12);
                    try(var st=c.prepareStatement("UPDATE donation_accounts SET balance=?,updated_at=?,player_name=? WHERE player_uuid=?")){
                        st.setLong(1,after);st.setLong(2,now);st.setString(3,owner.name());st.setString(4,owner.id().toString());
                        st.executeUpdate();
                    }
                    try(var st=c.prepareStatement("INSERT INTO donation_balance_ledger(id,player_uuid,delta,balance_after,reason,actor,source,idempotency_key,created_at) VALUES(?,?,?,?,'DONATION_SHOP_PURCHASE',?,'in-game-lavka',?,?)")){
                        st.setString(1,ledId);st.setString(2,owner.id().toString());st.setLong(3,-cmItem.price());st.setLong(4,after);
                        st.setString(5,owner.name());st.setString(6,purId);st.setLong(7,now);
                        st.executeUpdate();
                    }
                    try(var st=c.prepareStatement("INSERT INTO donation_purchases(id,player_uuid,player_name,item_id,price,price_donation,status,source,idempotency_key,created_at,updated_at) VALUES(?,?,?,?,?,?,'CLAIM_PENDING','in-game-lavka',?,?,?)")){
                        st.setString(1,purId);st.setString(2,owner.id().toString());st.setString(3,owner.name());st.setString(4,itemId);
                        st.setLong(5,cmItem.price());st.setLong(6,cmItem.price());st.setString(7,purId);st.setLong(8,now);st.setLong(9,now);
                        st.executeUpdate();
                    }
                    try(var st=c.prepareStatement("INSERT INTO donation_item_claims(id,player_uuid,item_id,amount,status,claimed_at,created_at,updated_at,purchase_id,actor) VALUES(?,?,?,1,'UNCLAIMED',0,?,?,?,?)")){
                        st.setString(1,clmId);st.setString(2,owner.id().toString());st.setString(3,itemId);st.setLong(4,now);st.setLong(5,now);st.setString(6,purId);st.setString(7,owner.name());
                        st.executeUpdate();
                    }
                    c.commit();
                    createdReceipt=clmId;
                    boughtLabel=cmItem.name();
                    spent=cmItem.price();
                }
            }
            // Purchase committed! Auto-deliver immediately if player still has a free slot; otherwise stays ready in Lavka pickup.
            final String rec=createdReceipt, lbl=boughtLabel;
            final long cost=spent;
            server.execute(()->{
                if(server.getPlayerList().getPlayer(owner.id())!=p)return;
                p.sendSystemMessage(Component.literal("§a[Лавка] Куплено: §f"+lbl+" §7(−"+cost+" "+currency+")"));
                if(p.getInventory().getFreeSlot()>=0 && trading(p)){
                    pickup(src,p,true,rec,false);
                }else if(PlayerMenu.still(p,ticket)){
                    Panel.menu(p,"serviceNotice","shop","Куплено: "+lbl+". Освободите слот и заберите во вкладке «Выдача».");
                }
            });
            return "";
        },"shop")?1:0;
    }

    private void deliverAutoJoinGrants(net.minecraft.server.MinecraftServer server, ServerPlayer p){
        var owner=Account.snapshot(p);
        try{worker.submit(()->{
            try(var c=open()){
                c.setAutoCommit(false);
                var grants=Delivery.autoJoinQueue(c,owner.id().toString(),true);
                if(grants.isEmpty()){c.rollback();return;}
                for(Delivery g : grants){
                    if(!g.supported())continue;
                    g.reserve(c);
                    c.commit();
                    var done=new CompletableFuture<Boolean>();
                    server.execute(()->{
                        try{
                            if(server.getPlayerList().getPlayer(owner.id())!=p || p.getInventory().getFreeSlot()<0){
                                done.complete(false);return;
                            }
                            int slot=p.getInventory().getFreeSlot();
                            p.getInventory().setItem(slot,g.stack());
                            ((me.copimine.fabric.mixin.SavePlayer)server.getPlayerList()).copimine$save(p);
                            p.containerMenu.broadcastChanges();
                            p.sendSystemMessage(Component.literal("§a[Выдача администратора] Получено: §f"+g.label()));
                            done.complete(true);
                        }catch(Exception ex){done.complete(false);}
                    });
                    boolean ok=false;
                    try{ok=done.get(10,TimeUnit.SECONDS);}catch(Exception ignored){}
                    g.finish(c,ok);
                    c.commit();
                }
            }catch(SQLException ignored){}
        });}catch(RejectedExecutionException ignored){}
    }

    /** Web Admin custom/vanilla item grant API (backwards-compatible 9-arg overload). */
    public static Map<String,Object> adminGrantItem(
            net.minecraft.server.MinecraftServer server,
            UUID targetUuid, String targetName,
            String itemId, int qty,
            String mode, String offlineFallback,
            String actor, String reason) {
        return adminGrantItem(server, targetUuid, targetName, itemId, qty, 100, mode, offlineFallback, actor, reason);
    }

    /** Web Admin custom/vanilla/narcotic item grant API with optional purity (1..100) for elixirs. */
    public static Map<String,Object> adminGrantItem(
            net.minecraft.server.MinecraftServer server,
            UUID targetUuid, String targetName,
            String itemId, int qty, int quality,
            String mode, String offlineFallback,
            String actor, String reason) {
        int safeQty=Math.max(1,Math.min(64,qty));
        int safeQual=Math.max(1,Math.min(100,quality<=0?100:quality));
        boolean isNarcotic=itemId!=null&&(itemId.startsWith("copimine:narcotic_")||me.copimine.fabric.narcotics.NarcoticsModule.ITEMS.containsKey(itemId.toLowerCase(Locale.ROOT)));
        ItemStack probe=isNarcotic
            ? me.copimine.fabric.narcotics.NarcoticsAdminApi.buildAdminDrugStack(itemId,Math.min(16,safeQty),safeQual)
            : Delivery.resolveItemStack(itemId,safeQty);
        if(probe.isEmpty()){
            return Map.of("ok",false,"error","Предмет не найден на сервере: "+itemId);
        }
        String canonicalItemId=isNarcotic&&!itemId.startsWith("copimine:narcotic_")?"copimine:narcotic_"+itemId.toLowerCase(Locale.ROOT):itemId;
        String grantId="adm-grant-"+UUID.randomUUID().toString().replace("-","").substring(0,16);
        String itemTitle=probe.getHoverName().getString();
        boolean wantInventory="inventory".equalsIgnoreCase(mode);
        ServerPlayer online=server.getPlayerList().getPlayer(targetUuid);

        if(wantInventory && online!=null && me.copimine.fabric.auth.AuthModule.isAuthenticated(online)){
            int slot=online.getInventory().getFreeSlot();
            if(slot>=0){
                ItemStack toGive=isNarcotic
                    ? me.copimine.fabric.narcotics.NarcoticsAdminApi.buildAdminDrugStack(canonicalItemId,Math.min(16,safeQty),safeQual)
                    : Delivery.resolveItemStack(canonicalItemId,safeQty);
                net.minecraft.world.item.component.CustomData.update(
                    net.minecraft.core.component.DataComponents.CUSTOM_DATA, toGive, t->{
                        t.putString("admin_grant_id",grantId);
                        t.putString("owner_uuid",targetUuid.toString());
                    });
                online.getInventory().setItem(slot,toGive);
                try{((me.copimine.fabric.mixin.SavePlayer)server.getPlayerList()).copimine$save(online);}catch(Throwable ignored){}
                online.containerMenu.broadcastChanges();
                online.sendSystemMessage(Component.literal("§a[Администрация] Вам выдан предмет: §f"+itemTitle+(toGive.getCount()>1?" ×"+toGive.getCount():"")));
                return Map.of("ok",true,"deliveredNow",true,"deliveryMode","inventory_now",
                    "grantId",grantId,"itemId",canonicalItemId,"itemName",itemTitle,"qty",toGive.getCount(),
                    "message","Предмет «"+itemTitle+"» ×"+toGive.getCount()+" выдан прямо в инвентарь "+online.getGameProfile().name()+".");
            }
        }

        // Queue in PostgreSQL (`LAVKA` or `AUTO_ON_JOIN`)
        String dbMode=!wantInventory?"LAVKA":("lavka".equalsIgnoreCase(offlineFallback)?"LAVKA":"AUTO_ON_JOIN");
        if(INSTANCE==null||!INSTANCE.isReady()){
            return Map.of("ok",false,"error","База экономики на сервере не подключена.");
        }
        try(var c=INSTANCE.open()){
            Delivery.ensureGrantsTable(c);
            long now=System.currentTimeMillis();
            try(var st=c.prepareStatement("INSERT INTO cm_admin_item_grants(grant_id,player_uuid,player_name,item_id,qty,delivery_mode,status,actor,reason,created_at,updated_at) VALUES(?,?,?,?,?,?,'PENDING',?,?,?,?)")){
                st.setString(1,grantId);st.setString(2,targetUuid.toString());st.setString(3,targetName==null?"":targetName);
                st.setString(4,canonicalItemId);st.setInt(5,isNarcotic?Math.min(16,safeQty):safeQty);st.setString(6,dbMode);
                st.setString(7,actor==null?"admin":actor);st.setString(8,reason==null?"":reason);
                st.setLong(9,now);st.setLong(10,now);
                st.executeUpdate();
            }
            INSTANCE.joinGrantsChecked.remove(targetUuid);
            if(online!=null && "LAVKA".equals(dbMode)){
                online.sendSystemMessage(Component.literal("§a[Лавка] Администрация отправила вам предмет: §f"+itemTitle+(safeQty>1?" ×"+safeQty:"")+" §7— заберите в Лавке (/cmshop)."));
            }
            String msg="LAVKA".equals(dbMode)
                ?"Предмет «"+itemTitle+"» ×"+(isNarcotic?Math.min(16,safeQty):safeQty)+" отправлен в Лавку (/cmshop → Выдача)."
                :"Игрок оффлайн (или инвентарь полон): «"+itemTitle+"» ×"+(isNarcotic?Math.min(16,safeQty):safeQty)+" выдастся автоматически при входе на сервер.";
            return Map.of("ok",true,"deliveredNow",false,"deliveryMode",dbMode.toLowerCase(Locale.ROOT),
                "grantId",grantId,"itemId",canonicalItemId,"itemName",itemTitle,"qty",isNarcotic?Math.min(16,safeQty):safeQty,"message",msg);
        }catch(SQLException ex){
            return Map.of("ok",false,"error","Ошибка записи выдачи в БД: "+ex.getSQLState());
        }
    }

    private static long cmBalanceOf(Connection c, UUID id){
        try(var st=c.prepareStatement("SELECT COALESCE(balance,0) FROM donation_accounts WHERE player_uuid=? LIMIT 1")){
            st.setString(1,id.toString());
            try(var rs=st.executeQuery()){return rs.next()?rs.getLong(1):0L;}
        }catch(SQLException ignored){return 0L;}
    }

    private static void ensureDonationAccount(Connection c, UUID id, String name, long now)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO donation_accounts(player_uuid,player_name,balance,created_at,updated_at) VALUES(?,?,0,?,?) ON CONFLICT (player_uuid) DO NOTHING")){
            st.setString(1,id.toString());st.setString(2,name);st.setLong(3,now);st.setLong(4,now);
            st.executeUpdate();
        }
    }

    private static long countPair(Connection c, String sql, String a, String b)throws SQLException{
        try(var st=c.prepareStatement(sql)){
            st.setString(1,a);st.setString(2,b);
            try(var rs=st.executeQuery()){return rs.next()?rs.getLong(1):0L;}
        }
    }
    private int pickup(CommandSourceStack src,ServerPlayer p,boolean claim,String delivery){
        return pickup(src,p,claim,delivery,false);
    }
    private int pickup(CommandSourceStack src,ServerPlayer p,boolean claim,String delivery,boolean bank){
        var owner=Account.snapshot(p);var server=src.getServer();var ticket=PlayerMenu.ticket(p);
        var page=bank?"bank":"shop";
        if(claim&&p.getInventory().getFreeSlot()<0)return uiFailure(src,page,
                bank?"Освободите слот в инвентаре. Купюра сохранена в банке.":"Освободите слот в инвентаре");
        async(src,()->{
            try(var c=open()){
                c.setAutoCommit(false);
                var queue=bank?Delivery.cash(c,owner.id().toString(),delivery)
                        :Delivery.queue(c,owner.id().toString(),claim,delivery);
                if(!claim){
                    var rows=queue.stream().map(q->new ServiceUi.Order(q.receipt(),q.label(),q.supported()).encode()).toArray(String[]::new);
                    pushView(src,p,ticket,()->{
                        if(!trading(p))return;
                        if(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p,ServiceCatalogFrame.ID)){
                            var typed=queue.stream().map(q->q.receipt()+"\t"+(q.supported()?"1":"0")+"\t"
                                +(q.amount()>0?"ar_note":q.item())+"\t"+ServiceCatalogRules.plainLabel(q.label(),256))
                                .toArray(String[]::new);
                            if(Panel.menu(p,"orderItems",typed))return;
                        }
                        if(!Panel.menu(p,"orders",rows))
                            Panel.show(p,"shop",queue.isEmpty()?new String[]{"Покупок к получению пока нет"}
                                    :queue.stream().map(Delivery::label).toArray(String[]::new));
                    });
                    return "";
                }
                if(queue.isEmpty()){
                    if(bank)return "Нет готовых купюр. Если АР списаны, сообщите администратору сумму и время снятия.";
                    var received=Delivery.completed(c,owner.id().toString(),delivery);
                    if(received.isPresent()){
                        server.execute(()->{
                            if(server.getPlayerList().getPlayer(owner.id())==p&&PlayerMenu.still(p,ticket))
                                Panel.show(p,"pickupReceipt",received.get(),delivery);
                            src.sendSuccess(()->Component.literal("Покупка уже получена • "+delivery),false);
                        });
                        return ""; // keep the specific receipt open
                    }
                    return "Нет готовых посылок. Проверьте статус заказа на сайте.";
                }
                var order=queue.getFirst();
                if(!order.supported())return "Неизвестный предмет. Заказ сохранён для проверки.";
                if(!server.isRunning())return "Сервер останавливается. Выдача не началась.";
                order.reserve(c);
                c.commit();
                // The worker may cancel only an operation the main-thread callback has never started.
                // Once the callback owns this gate, a timed-out/uncertain save stays fail-closed.
                var startedOrCancelled=new java.util.concurrent.atomic.AtomicBoolean();
                var done=new CompletableFuture<Boolean>();
                server.execute(()->{
                    if(!startedOrCancelled.compareAndSet(false,true))return;
                    try{
                        int slot=p.getInventory().getFreeSlot();
                        if(!server.isRunning() || server.getPlayerList().getPlayer(owner.id())!=p || slot<0 || !trading(p)
                            ||ticket!=null&&!PlayerMenu.still(p,ticket)){
                            done.complete(false);return;
                        }
                        var item=order.stack();
                        p.getInventory().setItem(slot,item);
                        ((me.copimine.fabric.mixin.SavePlayer)server.getPlayerList()).copimine$save(p);
                        if(!order.writtenTo(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR)
                                .resolve(owner.id()+".dat")))
                            throw new IOException("Saved player data lacks pickup receipt");
                        p.containerMenu.broadcastChanges();
                        done.complete(true);
                    }catch(Exception e){done.completeExceptionally(e);}
                });
                boolean ok;
                boolean queueTimedOut=false;
                try{
                    ok=done.get(15,TimeUnit.SECONDS);
                }catch(TimeoutException timeout){
                    if(!startedOrCancelled.compareAndSet(false,true))throw timeout;
                    // The queued task is now forbidden from modifying inventory, even if it runs later.
                    ok=false;
                    queueTimedOut=true;
                }
                order.finish(c,ok);
                c.commit();
                if(queueTimedOut)return bank?"Сервер не успел выдать купюру. Она ждёт у банковского терминала."
                        :"Сервер не успел выдать посылку. Она осталась в лавке.";
                if(ok)server.execute(()->{
                    if(server.getPlayerList().getPlayer(owner.id())==p){
                        if(PlayerMenu.still(p,ticket)){
                            if(bank)Panel.menu(p,"bankCashReceipt",order.amount()+" АР",order.receipt());
                            else Panel.show(p,"pickupReceipt",order.label(),order.receipt());
                        }
                        src.sendSuccess(()->Component.literal("Получено • "+order.label()),false);
                    }
                });
                return ok?"":bank?"Купюра сохранена. Заберите её у банковского терминала, когда освободится слот."
                        :"Слот занят или игрок вышел. Заказ возвращён в лавку.";
            }
        },page);return 1;
    }
    private static void audit(Connection c,String actor,String action,String account,long amount,String details)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO cmv4_bank_audit(time,actor,action,details,account_id,amount) VALUES(?,?,?,?,?,?)")){
            st.setLong(1,System.currentTimeMillis());st.setString(2,actor);st.setString(3,action);st.setString(4,details);st.setString(5,account);st.setLong(6,amount);
            if(st.executeUpdate()!=1)throw new SQLException("Audit unavailable");
        }
    }
    private final Map<UUID,Draft> issues=new HashMap<>();
    private int admin(CommandSourceStack src,ServerPlayer player,long amount,boolean credit){
        if(!src.permissions().hasPermission(Permissions.COMMANDS_ADMIN)||amount==0||credit!=(amount>0))return 0;
        var d=new Draft(Account.snapshot(player),amount,UUID.randomUUID().toString(),System.nanoTime()+30_000_000_000L);
        if(src.getEntity() instanceof ServerPlayer op){
            issues.put(op.getUUID(),d);
            Panel.show(op,"issue",d.to().name(),""+amount,d.token(),d.to().id().toString());
            return 1;
        }
        if(src.getEntity()!=null)return 0;
        return issue(src,d,"console");
    }
    private int approve(CommandSourceStack src,String key){
        if(!src.permissions().hasPermission(Permissions.COMMANDS_ADMIN)||!(src.getEntity() instanceof ServerPlayer op))return 0;
        var d=issues.get(op.getUUID());
        if(d==null||!d.token().equals(key)||d.expires()<System.nanoTime()){
            return uiFailure(src,"admin","Запрос истёк или исполнен");
        }
        int queued=issue(src,d,op.getUUID().toString());
        if(queued==1)issues.remove(op.getUUID(),d);
        return queued;
    }
    private int issue(CommandSourceStack src,Draft d,String administrator){
        var target=d.to();long amount=d.amount();boolean credit=amount>0;
        var server=src.getServer();
        boolean queued=async(src,()->{
            try(var c=open()){
                c.setAutoCommit(false);String a=account(target.id());
                ensureAccount(c,a,target);
                long before=lock(c,a);
                long after=Math.addExact(before,amount);
                if(after<0){c.rollback();return "Баланс не может стать отрицательным";}
                long now=System.currentTimeMillis();update(c,a,after,now);
                String tx="admin:"+d.token(),action=credit?"ADMIN_CREDIT":"ADMIN_DEBIT";
                insertLedger(c,tx,a,"",target.id().toString(),action,Math.abs(amount),after,
                        tx,administrator,"balance change "+amount,now);
                audit(c,administrator,action,a,amount,tx+" "+a+" "+before+" -> "+after);
                c.commit();publish();
                server.execute(()->{
                    var recipient=server.getPlayerList().getPlayer(target.id());
                    if(recipient!=null)recipient.sendSystemMessage(Component.literal("Банк • "+(credit?"+":"")+amount+" AR   Баланс "+after+" AR"));
                });
                return (credit?"Начислено ":"Списано ")+Math.abs(amount)+" AR "+target.name();
            }
        },"admin");
        return queued?1:0;
    }
    private static List<String> historyLines(Connection c,UUID id,int limit,boolean legacy)throws SQLException{
        var lines=new ArrayList<String>();
        try(var st=c.prepareStatement("SELECT tx_type, amount, balance_after FROM cmv4_bank_ledger "
                +"WHERE account_id=? ORDER BY created_at DESC,tx_id DESC LIMIT ?")){
            st.setString(1,account(id));st.setInt(2,limit);
            try(var r=st.executeQuery()){
                while(r.next()){
                    if(legacy){lines.add(r.getString(1)+" "+r.getLong(2)+" → "+r.getLong(3));continue;}
                    var type=switch(r.getString(1)){
                        case "DEPOSIT"->"Взнос  +";case "WITHDRAW"->"Снятие  −";
                        case "AR_SHOP_PURCHASE"->"Покупка  −";
                        case "TRANSFER_IN"->"Входящий  +";case "TRANSFER_OUT"->"Исходящий  −";
                        case "ADMIN_CREDIT"->"Начислено  +";case "ADMIN_DEBIT"->"Списано  −";
                        default->"Операция  ";
                    };
                    lines.add(type+r.getLong(2)+"   →   "+r.getLong(3)+" AR");
                }
            }
        }
        return lines;
    }
    private int history(CommandSourceStack src,ServerPlayer player){
        var target=Account.snapshot(player);var ticket=PlayerMenu.ticket(player);
        boolean modern=net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player,Panel.Menu.ID);
        return async(src,()->{
            List<String> rows;
            try(var c=open()){rows=historyLines(c,target.id(),modern?24:10,!modern);}
            pushView(src,player,ticket,()->{
                if(!Panel.menu(player,"bankHistory",rows.toArray(String[]::new)))
                    src.sendSuccess(()->Component.literal(rows.isEmpty()?"История пуста":"История:\n"+String.join("\n",rows)),false);
            });
            return "";
        },"bank")?1:0;
    }
    private int top(CommandSourceStack src,ServerPlayer player){
        if(!isReady()){Panel.show(player,"offline","Банк временно недоступен");return 0;}
        var ticket=PlayerMenu.ticket(player);
        try{worker.submit(()->{
            var lines=new ArrayList<String>();
            try(var c=open();var st=c.prepareStatement(
                    "SELECT owner_name,balance FROM cmv4_bank_accounts WHERE status='ACTIVE' AND account_type='PLAYER' AND currency='AR' ORDER BY balance DESC LIMIT 10")){
                st.setQueryTimeout(5);
                try(var rs=st.executeQuery()){
                    int rank=1;
                    while(rs.next())lines.add((rank++)+".  "+rs.getString(1)+"   "+rs.getLong(2)+" AR");
                }
                if(lines.isEmpty())lines.add("Пока нет активных счетов");
            }catch(SQLException e){lines.add("База временно недоступна");}
            pushView(src,player,ticket,()->Panel.show(player,"bankTop",lines.toArray(String[]::new)));
        });}catch(RejectedExecutionException full){uiFailure(src,"bank","Очередь операций занята");}
        return 1;
    }
    private static void push(CommandSourceStack src,ServerPlayer p,Runnable action){
        var server=src.getServer();
        server.execute(()->{
            if(server.getPlayerList().getPlayer(p.getUUID())==p
                    && me.copimine.fabric.auth.AuthModule.isAuthenticated(p))action.run();
        });
    }
    private static void pushView(CommandSourceStack src,ServerPlayer p,UUID ticket,Runnable action){
        push(src,p,()->{if(PlayerMenu.still(p,ticket))action.run();});
    }
    private static int uiFailure(CommandSourceStack src,String page,String message){
        if(src.getEntity() instanceof ServerPlayer p &&
                me.copimine.fabric.auth.AuthModule.isAuthenticated(p))
            Panel.menu(p,"serviceNotice",page,message);
        src.sendFailure(Component.literal(message));
        return 0;
    }
    private boolean async(CommandSourceStack src,java.util.concurrent.Callable<String> task){
        return async(src,task,null);
    }
    private boolean async(CommandSourceStack src,java.util.concurrent.Callable<String> task,String returnPage){
        var server=src.getServer();
        if(src.getEntity() instanceof ServerPlayer p && !me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return false;
        var ticket=src.getEntity() instanceof ServerPlayer pp?PlayerMenu.ticket(pp):null;
        if(!isReady()){uiFailure(src,returnPage==null?"bank":returnPage,"Экономика не подключена");return false;}
        try{worker.submit(()->{
            String message;
            try{message=task.call();}
            catch(Exception e){
                message="Операция не подтверждена. Проверьте историю перед повтором.";
                System.err.println("Economy operation failed: "+e.getClass().getSimpleName()+
                        (e instanceof SQLException sql?" SQLState="+sql.getSQLState():""));
            }
            final String result=message;
            if(!result.isEmpty()){
                if(returnPage!=null && src.getEntity() instanceof ServerPlayer p)
                    pushView(src,p,ticket,()->Panel.menu(p,"serviceNotice",returnPage,result));
                server.execute(()->src.sendSuccess(()->Component.literal(result),false));
            }
        });return true;}catch(RejectedExecutionException full){
            uiFailure(src,returnPage==null?"bank":returnPage,"Очередь операций занята");
            return false;
        }
    }
    static void ensureAccount(Connection c,String id,Account p)throws SQLException{
        if(!id.equals(account(p.id())))throw new SQLException("Account identity mismatch");
        ensurePlayerAccount(c,p.id(),p.name());
    }
    static long scalar(Connection c,String sql,String value)throws SQLException{
        try(var st=c.prepareStatement(sql)){st.setString(1,value);try(var rs=st.executeQuery()){return rs.next()?rs.getLong(1):0;}}
    }
    private static final class DriverShim implements Driver {
        private final Driver delegate;
        DriverShim(Driver delegate){this.delegate=delegate;}
        public Connection connect(String url,Properties info)throws SQLException{return delegate.connect(url,info);}
        public boolean acceptsURL(String url)throws SQLException{return delegate.acceptsURL(url);}
        public DriverPropertyInfo[] getPropertyInfo(String url,Properties info)throws SQLException{return delegate.getPropertyInfo(url,info);}
        public int getMajorVersion(){return delegate.getMajorVersion();}
        public int getMinorVersion(){return delegate.getMinorVersion();}
        public boolean jdbcCompliant(){return delegate.jdbcCompliant();}
        public Logger getParentLogger()throws SQLFeatureNotSupportedException{return delegate.getParentLogger();}
    }
}