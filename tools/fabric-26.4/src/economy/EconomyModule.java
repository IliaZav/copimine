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
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import static net.minecraft.commands.Commands.*;

/**
 * PostgreSQL adapter for the existing cmv4 bank schema. All SQL runs on a
 * dedicated executor, never on the server tick. A missing driver or URL is a
 * hard, visible failure; the module never invents a fake balance.
 */
public final class EconomyModule implements DedicatedServerModInitializer {
    private static final Path DIR=FabricLoader.getInstance().getConfigDir().resolve("copimine");
    private static final Path CONFIG=DIR.resolve("economy.properties");
    private static EconomyModule INSTANCE;
    private final ExecutorService worker=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(128),r->{
        var t=new Thread(r,"CopiMine-Economy");t.setDaemon(true);return t;});
    private String url,user,password;
    private volatile boolean ready;
    private record Account(UUID id,String name) {
        static Account snapshot(ServerPlayer p){return new Account(p.getUUID(),p.getName().getString());}
    }

    @Override public void onInitializeServer(){
        INSTANCE=this;
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            drafts.remove(handler.player.getUUID());issues.remove(handler.player.getUUID());
        });
        loadConfig();
        publish();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%1200==0){
                issues.values().removeIf(d->d.expires()<System.nanoTime());
                drafts.values().removeIf(d->d.expires()<System.nanoTime());
                publish();
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(s->worker.shutdown());
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmeco").executes(c->dashboard(c.getSource(),c.getSource().getPlayerOrException()));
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
                        ready?"Экономика перезагружена":"Экономика отключена"),false);return 1;}));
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
            ready=Boolean.parseBoolean(p.getProperty("enabled","false"));
            url=p.getProperty("jdbcUrl","");user=p.getProperty("user","");password=p.getProperty("password","");
            if(ready){
                ensureDriver();
                worker.execute(()->{
                    try(var c=open();var st=c.createStatement()){
                        st.executeQuery("SELECT a.account_id,l.tx_id FROM cmv4_bank_accounts a LEFT JOIN cmv4_bank_ledger l ON l.account_id=a.account_id LIMIT 0").close();
                        System.out.println("COPIMINE_ECONOMY_READY");
                    }catch(SQLException bad){ready=false;System.err.println("Bank unavailable SQLState="+bad.getSQLState());}
                });
            }
        }catch(IOException e){ready=false;e.printStackTrace();}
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
    private Connection open() throws SQLException {
        if(!ready)throw new SQLException("Экономика не настроена: config/copimine/economy.properties");
        var options=new Properties();
        options.setProperty("user",user);options.setProperty("password",password);
        options.setProperty("connectTimeout","4");options.setProperty("socketTimeout","12");
        options.setProperty("options","-c lock_timeout=3000 -c statement_timeout=8000");
        return DriverManager.getConnection(url,options);
    }
    private static String account(UUID id){return "ar:"+id;}
    /** Opens the bank from a physical bank terminal. */
    public static void openBank(ServerPlayer p){
        if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return;
        if(INSTANCE==null){Panel.show(p,"offline","Банк ещё не инициализирован");return;}
        INSTANCE.dashboard(p.createCommandSourceStack(),p);
    }
    public static boolean ready(){return INSTANCE!=null&&INSTANCE.ready;}
    private void publish(){
        if(!ready){me.copimine.fabric.PublicFeed.publish("bank",Map.of("available",false,"currency","AR"));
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
        if(!ready){me.copimine.fabric.Panel.show(p,"offline","Банк временно недоступен");return 0;}
        var owner=Account.snapshot(p);var server=src.getServer();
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
                try(var st=c.prepareStatement("SELECT tx_type, amount, balance_after FROM cmv4_bank_ledger WHERE account_id=? ORDER BY created_at DESC LIMIT 10")){
                    st.setString(1,account(owner.id()));
                    try(var r=st.executeQuery()){
                        while(r.next()){
                            var type=switch(r.getString(1)){
                                case "TRANSFER_IN"->"Входящий  +";case "TRANSFER_OUT"->"Исходящий  −";
                                case "ADMIN_CREDIT"->"Начислено  +";case "ADMIN_DEBIT"->"Списано  −";
                                default->"Операция  ";
                            };
                            lines.add(type+r.getLong(2)+"   →   "+r.getLong(3)+" AR");
                        }
                    }
                }
                c.commit();
            }
            server.execute(()->{if(server.getPlayerList().getPlayer(owner.id())==p)
                me.copimine.fabric.Panel.show(p,"bank",lines.toArray(String[]::new));});
            return "";
        });return 1;
    }
    private int balance(CommandSourceStack src,ServerPlayer player){
        var target=Account.snapshot(player);
        async(src,()->{
            try(var c=open()){
                long value=scalar(c,"SELECT COALESCE(balance,0) FROM cmv4_bank_accounts WHERE account_id=? AND status='ACTIVE'",
                        account(target.id()));
                return target.name()+": "+value+" AR";
            }
        });
        return 1;
    }
    private int pay(CommandSourceStack src,ServerPlayer sender,ServerPlayer recipient,long amount){
        if(!ready || sender==recipient || amount<1 || amount>1_000_000_000L){
            src.sendFailure(Component.literal(!ready?"Банк недоступен":"Проверьте получателя и сумму"));return 0;
        }
        draft(src,sender,Account.snapshot(recipient),amount);
        return 1;
    }
    private record Draft(Account to,long amount,String token,long expires){}
    private final Map<UUID,Draft> drafts=new HashMap<>();
    private int payName(CommandSourceStack src,ServerPlayer sender,String name,long amount){
        if(!ready||amount<1||amount>1_000_000_000L||sender.getName().getString().equalsIgnoreCase(name)){
            src.sendFailure(Component.literal(!ready?"Банк недоступен":"Проверьте получателя и сумму"));return 0;
        }
        var server=src.getServer();
        var online=server.getPlayerList().getPlayerByName(name);
        if(online!=null)return pay(src,sender,online,amount);
        try{worker.submit(()->{
            try(var c=open();var st=c.prepareStatement("SELECT uuid,name FROM cmv4_players WHERE lower(name)=lower(?) LIMIT 2")){
                st.setString(1,name);
                try(var rs=st.executeQuery()){
                    if(!rs.next()){server.execute(()->src.sendFailure(Component.literal("Игрок не найден")));return;}
                    var target=new Account(UUID.fromString(rs.getString(1)),rs.getString(2));
                    if(rs.next()){server.execute(()->src.sendFailure(Component.literal("Несколько игроков с таким именем. Укажите UUID")));return;}
                    server.execute(()->draft(src,sender,target,amount));
                }
            }catch(Exception e){server.execute(()->src.sendFailure(Component.literal("Игрок не найден или база недоступна")));}
        });}catch(RejectedExecutionException full){src.sendFailure(Component.literal("Очередь операций занята"));}
        return 1;
    }
    private int payUuid(CommandSourceStack src,ServerPlayer sender,String text,long amount){
        final UUID id;
        try{id=UUID.fromString(text);}catch(IllegalArgumentException e){src.sendFailure(Component.literal("Некорректный UUID"));return 0;}
        if(!ready||amount<1||amount>1_000_000_000L||sender.getUUID().equals(id)){
            src.sendFailure(Component.literal(!ready?"Банк недоступен":"Проверьте получателя и сумму"));return 0;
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
            src.sendFailure(Component.literal("Запрос устарел или уже обработан"));return 0;
        }
        drafts.remove(sender.getUUID());
        var from=Account.snapshot(sender);
        var to=d.to();long amount=d.amount();var server=src.getServer();
        async(src,()->{
            String idem="transfer:"+d.token();
            try(var c=open()){
                c.setAutoCommit(false);
                String a=account(from.id()),b=account(to.id());
                if(a.equals(b))return "Нельзя перевести самому себе";
                boolean forward=a.compareTo(b)<0;
                ensureAccount(c,forward?a:b,forward?from:to);
                ensureAccount(c,forward?b:a,forward?to:from);
                long first=lock(c,forward?a:b),second=lock(c,forward?b:a);
                long ab=forward?first:second,bb=forward?second:first;
                long after=Math.addExact(bb,amount);
                if(ab<amount){c.rollback();return "Недостаточно средств: "+ab;}
                long now=System.currentTimeMillis();
                update(c,a,ab-amount,now);update(c,b,after,now);
                insertLedger(c,idem+":out",a,b,from.id().toString(),
                        "TRANSFER_OUT",amount,ab-amount,idem+":out",from.name(),"to:"+to.id(),now);
                insertLedger(c,idem+":in",b,a,to.id().toString(),
                        "TRANSFER_IN",amount,after,idem+":in",from.name(),"from:"+from.id(),now);
                try(var st=c.prepareStatement("INSERT INTO cmv4_bank_transfers(tx_id,from_account_id,to_account_id,amount,currency,status,idempotency_key,created_at,actor,details) VALUES(?,?,?,?, 'AR','COMMITTED',?,?,?,?)")){
                    st.setString(1,idem);st.setString(2,a);st.setString(3,b);
                    st.setLong(4,amount);st.setString(5,idem);st.setLong(6,now);st.setString(7,from.name());
                    st.setString(8,"minecraft transfer");st.executeUpdate();
                }
                c.commit();publish();
                me.copimine.fabric.PublicFeed.publishEvent("bank.transfer.completed",Map.of(
                        "from",from.id().toString(),"to",to.id().toString(),"amount",amount,"currency","AR"));
                server.execute(()->{
                    if(server.getPlayerList().getPlayer(from.id())==sender)
                        me.copimine.fabric.Panel.show(sender,"receipt",idem,to.name(),""+amount);
                });
                return "Переведено "+amount+" AR игроку "+to.name();
            }
        });
        return 1;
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
                audit(c,administrator,freeze?"ACCOUNT_FROZEN":"ACCOUNT_UNFROZEN",a);
                c.commit();publish();
                return (freeze?"Счёт заблокирован: ":"Счёт разблокирован: ")+target.name();
            }
        });
        return 1;
    }
    private static void audit(Connection c,String actor,String action,String details)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO audit(time,actor,action,details,admin_only) VALUES(?,?,?,?,1)")){
            st.setLong(1,System.currentTimeMillis());st.setString(2,actor);st.setString(3,action);st.setString(4,details);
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
            src.sendFailure(Component.literal("Запрос истёк или исполнен"));return 0;
        }
        issues.remove(op.getUUID());
        return issue(src,d,op.getUUID().toString());
    }
    private int issue(CommandSourceStack src,Draft d,String administrator){
        var target=d.to();long amount=d.amount();boolean credit=amount>0;
        var server=src.getServer();
        async(src,()->{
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
                audit(c,administrator,action,tx+" "+a+" "+before+" -> "+after);
                c.commit();publish();
                server.execute(()->{
                    var recipient=server.getPlayerList().getPlayer(target.id());
                    if(recipient!=null)recipient.sendSystemMessage(Component.literal("Банк • "+(credit?"+":"")+amount+" AR   Баланс "+after+" AR"));
                });
                return (credit?"Начислено ":"Списано ")+Math.abs(amount)+" AR "+target.name();
            }
        });
        return 1;
    }
    private int history(CommandSourceStack src,ServerPlayer player){
        var target=Account.snapshot(player);
        async(src,()->{
            var out=new StringBuilder("История:\n");
            try(var c=open();var st=c.prepareStatement(
                    "SELECT tx_type,amount,balance_after,created_at FROM cmv4_bank_ledger WHERE account_id=? ORDER BY created_at DESC LIMIT 10")){
                st.setString(1,account(target.id()));
                try(var rs=st.executeQuery()){
                    while(rs.next())out.append(rs.getString(1)).append(' ').append(rs.getLong(2))
                            .append(" → ").append(rs.getLong(3)).append('\n');
                }
            }
            return out.toString();
        });
        return 1;
    }
    private int top(CommandSourceStack src,ServerPlayer player){
        if(!ready){Panel.show(player,"offline","Банк временно недоступен");return 0;}
        var server=src.getServer();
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
            server.execute(()->{if(server.getPlayerList().getPlayer(player.getUUID())==player)
                Panel.show(player,"bankTop",lines.toArray(String[]::new));});
        });}catch(RejectedExecutionException full){src.sendFailure(Component.literal("Очередь операций занята"));}
        return 1;
    }
    private void async(CommandSourceStack src,java.util.concurrent.Callable<String> task){
        var server=src.getServer();
        if(src.getEntity() instanceof ServerPlayer p && !me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return;
        if(!ready){src.sendFailure(Component.literal("Экономика не подключена"));return;}
        try{worker.submit(()->{
            String message;
            try{message=task.call();}
            catch(Exception e){
                message="Операция не подтверждена. Проверьте историю перед повтором.";
                System.err.println("Economy operation failed: "+e.getClass().getSimpleName()+
                        (e instanceof SQLException sql?" SQLState="+sql.getSQLState():""));
            }
            final String result=message;
            if(!result.isEmpty())server.execute(()->src.sendSuccess(()->Component.literal(result),false));
        });}catch(RejectedExecutionException full){
            src.sendFailure(Component.literal("Очередь операций занята"));
        }
    }
    private static void ensureAccount(Connection c,String id,Account p)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO cmv4_bank_accounts(account_id,owner_uuid,owner_name,account_type,currency,balance,status,version,created_at,updated_at) VALUES(?,?,?,'PLAYER','AR',0,'ACTIVE',0,?,?) ON CONFLICT(account_id) DO NOTHING")){
            long now=System.currentTimeMillis();
            st.setString(1,id);st.setString(2,p.id().toString());st.setString(3,p.name());
            st.setLong(4,now);st.setLong(5,now);st.executeUpdate();
        }
    }
    private static long lock(Connection c,String id)throws SQLException{
        try(var st=c.prepareStatement("SELECT COALESCE(balance,0) FROM cmv4_bank_accounts WHERE account_id=? AND status='ACTIVE' AND currency='AR' AND account_type='PLAYER' AND owner_uuid=? FOR UPDATE")){
            st.setString(1,id);st.setString(2,id.substring(3));
            try(var rs=st.executeQuery()){
                if(!rs.next())throw new SQLException("No active player account");
                return rs.getLong(1);
            }
        }
    }
    private static void update(Connection c,String id,long value,long now)throws SQLException{
        try(var st=c.prepareStatement("UPDATE cmv4_bank_accounts SET balance=?,version=version+1,updated_at=? WHERE account_id=? AND currency='AR' AND account_type='PLAYER' AND status='ACTIVE'")){
            st.setLong(1,value);st.setLong(2,now);st.setString(3,id);if(st.executeUpdate()!=1)throw new SQLException("Account update failed");
        }
    }
    private static void insertLedger(Connection c,String tx,String account,String counter,String player,
                                     String type,long amount,long after,String idem,String actor,String details,long now)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO cmv4_bank_ledger(tx_id,account_id,counterparty_account_id,player_uuid,tx_type,amount,balance_after,idempotency_key,status,created_at,actor,details) VALUES(?,?,?,?,?,?,?,?,'COMMITTED',?,?,?)")){
            st.setString(1,tx);st.setString(2,account);st.setString(3,counter);st.setString(4,player);
            st.setString(5,type);st.setLong(6,amount);st.setLong(7,after);st.setString(8,idem);
            st.setLong(9,now);st.setString(10,actor);st.setString(11,details);st.executeUpdate();
        }
    }
    private static long scalar(Connection c,String sql,String value)throws SQLException{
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