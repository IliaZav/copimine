package me.copimine.fabric.economy;

import java.io.*;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;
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
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{
        var t=new Thread(r,"CopiMine-Economy");t.setDaemon(true);return t;});
    private String url,user,password;
    private volatile boolean ready;
    private net.minecraft.server.MinecraftServer server;

    @Override public void onInitializeServer(){
        loadConfig();
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmeco");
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
            root.then(literal("history").executes(c->history(c.getSource(),
                c.getSource().getPlayerOrException())));
            root.then(literal("admin").then(literal("credit").then(argument("player",EntityArgument.player())
                .then(argument("amount",net.minecraft.commands.arguments.LongArgument.longArg(1,1_000_000_000))
                    .then(literal("confirm").executes(c->admin(c.getSource(),EntityArgument.getPlayer(c,"player"),
                        net.minecraft.commands.arguments.LongArgument.getLong(c,"amount"),true))))))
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
            if(ready)ensureDriver();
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
        return DriverManager.getConnection(url,user,password);
    }
    private static String account(UUID id){return "ar:"+id;}
    private int balance(CommandSourceStack src,ServerPlayer target){
        async(src,()->{
            try(var c=open()){
                long value=scalar(c,"SELECT COALESCE(balance,0) FROM cmv4_bank_accounts WHERE account_id=? AND status='ACTIVE'",
                        account(target.getUUID()));
                return target.getName().getString()+": "+value+" AR";
            }
        });
        return 1;
    }
    private int pay(CommandSourceStack src,ServerPlayer from,ServerPlayer to,long amount){
        async(src,()->{
            String idem="transfer:"+UUID.randomUUID();
            try(var c=open()){
                c.setAutoCommit(false);
                String a=account(from.getUUID()),b=account(to.getUUID());
                if(a.equals(b))return "Нельзя перевести самому себе";
                ensureAccount(c,a,from);
                ensureAccount(c,b,to);
                long ab=lock(c,a),bb=lock(c,b);
                if(ab<amount){c.rollback();return "Недостаточно средств: "+ab;}
                long now=System.currentTimeMillis();
                update(c,a,ab-amount,now);update(c,b,bb+amount,now);
                insertLedger(c,UUID.randomUUID().toString(),a,b,from.getUUID().toString(),
                        "TRANSFER_OUT",amount,ab-amount,idem,"player","to:"+to.getUUID(),now);
                insertLedger(c,UUID.randomUUID().toString(),b,a,to.getUUID().toString(),
                        "TRANSFER_IN",amount,bb+amount,idem,"player","from:"+from.getUUID(),now);
                try(var st=c.prepareStatement("INSERT INTO cmv4_bank_transfers(tx_id,from_account_id,to_account_id,amount,currency,status,idempotency_key,created_at,actor,details) VALUES(?,?,?,?, 'AR','COMMITTED',?,?,?,?)")){
                    st.setString(1,UUID.randomUUID().toString());st.setString(2,a);st.setString(3,b);
                    st.setLong(4,amount);st.setString(5,idem);st.setLong(6,now);st.setString(7,"player");
                    st.setString(8,"minecraft transfer");st.executeUpdate();
                }
                c.commit();
                return "Переведено "+amount+" AR игроку "+to.getName().getString();
            }
        });
        return 1;
    }
    private int admin(CommandSourceStack src,ServerPlayer target,long amount,boolean credit){
        async(src,()->{
            try(var c=open()){
                c.setAutoCommit(false);String a=account(target.getUUID());
                ensureAccount(c,a,target);
                long before=lock(c,a);
                long after=before+amount;
                if(after<0){c.rollback();return "Баланс не может стать отрицательным";}
                long now=System.currentTimeMillis();update(c,a,after,now);
                insertLedger(c,UUID.randomUUID().toString(),a,"",target.getUUID().toString(),
                        credit?"ADMIN_CREDIT":"ADMIN_DEBIT",Math.abs(amount),after,
                        "admin:"+UUID.randomUUID(),"console",credit?"admin credit":"admin debit",now);
                c.commit();
                return (credit?"Начислено ":"Списано ")+Math.abs(amount)+" AR "+target.getName().getString();
            }
        });
        return 1;
    }
    private int history(CommandSourceStack src,ServerPlayer target){
        async(src,()->{
            var out=new StringBuilder("История:\n");
            try(var c=open();var st=c.prepareStatement(
                    "SELECT tx_type,amount,balance_after,created_at FROM cmv4_bank_ledger WHERE account_id=? ORDER BY created_at DESC LIMIT 10")){
                st.setString(1,account(target.getUUID()));
                try(var rs=st.executeQuery()){
                    while(rs.next())out.append(rs.getString(1)).append(' ').append(rs.getLong(2))
                            .append(" → ").append(rs.getLong(3)).append('\n');
                }
            }
            return out.toString();
        });
        return 1;
    }
    private void async(CommandSourceStack src,java.util.concurrent.Callable<String> task){
        var server=src.getServer();
        worker.submit(()->{
            String message;
            try{message=task.call();}
            catch(Exception e){message="Ошибка экономики: "+e.getMessage();}
            final String result=message;
            server.execute(()->src.sendSuccess(()->Component.literal(result),false));
        });
    }
    private static void ensureAccount(Connection c,String id,ServerPlayer p)throws SQLException{
        try(var st=c.prepareStatement("INSERT INTO cmv4_bank_accounts(account_id,owner_uuid,owner_name,account_type,currency,balance,status,version,created_at,updated_at) VALUES(?,?,?,'PLAYER','AR',0,'ACTIVE',0,?,?) ON CONFLICT(account_id) DO UPDATE SET owner_name=excluded.owner_name,updated_at=excluded.updated_at")){
            long now=System.currentTimeMillis();
            st.setString(1,id);st.setString(2,p.getUUID().toString());st.setString(3,p.getName().getString());
            st.setLong(4,now);st.setLong(5,now);st.executeUpdate();
        }
    }
    private static long lock(Connection c,String id)throws SQLException{
        try(var st=c.prepareStatement("SELECT COALESCE(balance,0) FROM cmv4_bank_accounts WHERE account_id=? FOR UPDATE")){
            st.setString(1,id);try(var rs=st.executeQuery()){return rs.next()?rs.getLong(1):0;}
        }
    }
    private static void update(Connection c,String id,long value,long now)throws SQLException{
        try(var st=c.prepareStatement("UPDATE cmv4_bank_accounts SET balance=?,version=version+1,updated_at=? WHERE account_id=?")){
            st.setLong(1,value);st.setLong(2,now);st.setString(3,id);st.executeUpdate();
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