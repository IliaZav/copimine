package me.copimine.fabric.auth;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import static net.minecraft.commands.Commands.*;

/**
 * Fail-closed login gate for a copied AuthMe database.
 *
 * <p>This module is disabled by default. It verifies existing AuthMe BCrypt,
 * SaltedSHA and SHA256 rows and never rewrites a password during login. It is
 * deliberately not enabled on the public server until a copy of the real
 * database has been tested. The movement/interaction gate is a second line of
 * defence; a production switch still requires the AuthMe migration review.</p>
 */
public final class AuthModule implements DedicatedServerModInitializer {
    private static final Path DIR=FabricLoader.getInstance().getConfigDir().resolve("copimine");
    private static final Path CONFIG=DIR.resolve("auth.properties");
    private static final Set<UUID> authenticated=ConcurrentHashMap.newKeySet();
    private static volatile boolean required;
    private final ExecutorService worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(64),r->{
        var t=new Thread(r,"CopiMine-Auth");t.setDaemon(true);return t;});
    private String url="",user="",password="",table="authme";
    private volatile boolean ready;
    public static boolean required(){return required;}
    public static boolean isAuthenticated(ServerPlayer p){return !required||authenticated.contains(p.getUUID());}
    public static boolean allowsCommand(CommandSourceStack source,String command){
        if(!required)return true;
        var entity=source.getEntity();
        if(!(entity instanceof ServerPlayer p))return true;
        if(authenticated.contains(p.getUUID()))return true;
        String line=command.startsWith("/")?command.substring(1):command;
        return line.startsWith("login ")||line.equals("login")||line.startsWith("register ")||
                line.equals("register")||line.equals("authstatus");
    }

    @Override public void onInitializeServer(){
        load();
        ServerPlayConnectionEvents.JOIN.register((handler,packets,server)->{
            if(!required)return;
            var p=handler.player;
            authenticated.remove(p.getUUID());
            p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,40,2,false,false));
            p.sendSystemMessage(Component.literal(ready
                    ? "Введите /login <пароль> или /register <пароль> <пароль>."
                    : "Сервис входа временно недоступен. Сообщите администратору."));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->authenticated.remove(handler.player.getUUID()));
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(!required||server.getTickCount()%20!=0)return;
            for(var p:server.getPlayerList().getPlayers())
                if(!authenticated.contains(p.getUUID()))
                    p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,30,2,false,false));
        });
        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message,player,type)->!required||authenticated.contains(player.getUUID()));
        AttackBlockCallback.EVENT.register((p,w,h,pos,d)->gate(p));
        UseBlockCallback.EVENT.register((p,w,h,hit)->gate(p));
        AttackEntityCallback.EVENT.register((p,w,h,e,hit)->gate(p));
        PlayerBlockBreakEvents.BEFORE.register((w,p,pos,state,block)->!required||authenticated.contains(p.getUUID()));
        ServerPlayerEvents.ALLOW_DEATH.register((p,s,d)->!required||authenticated.contains(p.getUUID()));
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            dispatcher.register(literal("login").then(argument("password",
                    net.minecraft.commands.arguments.StringArgument.word())
                .executes(c->login(c.getSource().getPlayerOrException(),
                    net.minecraft.commands.arguments.StringArgument.getString(c,"password")))));
            dispatcher.register(literal("register")
                .then(argument("password",net.minecraft.commands.arguments.StringArgument.word())
                .then(argument("confirm",net.minecraft.commands.arguments.StringArgument.word())
                    .executes(c->register(c.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.StringArgument.getString(c,"password"),
                        net.minecraft.commands.arguments.StringArgument.getString(c,"confirm"))))));
            dispatcher.register(literal("authstatus").executes(c->{
                var p=c.getSource().getPlayerOrException();
                c.getSource().sendSuccess(()->Component.literal(!required?"Auth отключён"
                        :(ready?(authenticated.contains(p.getUUID())?"Авторизован":"Не авторизован")
                        :"Auth недоступен")),false);
                return 1;
            }));
            dispatcher.register(literal("authcheck")
                .requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .then(argument("name",net.minecraft.commands.arguments.StringArgument.word())
                .then(argument("password",net.minecraft.commands.arguments.StringArgument.word())
                    .executes(c->check(c.getSource(),
                        net.minecraft.commands.arguments.StringArgument.getString(c,"name"),
                        net.minecraft.commands.arguments.StringArgument.getString(c,"password"))))));
        });
    }

    private InteractionResult gate(net.minecraft.world.entity.player.Player p){
        if(required&&p instanceof ServerPlayer sp&&!authenticated.contains(sp.getUUID()))
            return InteractionResult.FAIL;
        return InteractionResult.PASS;
    }

    private int check(CommandSourceStack src,String name,String plain){
        if(!ready){src.sendFailure(Component.literal(required?"Auth недоступен":"Auth отключён"));return 0;}
        worker.submit(()->{
            boolean ok=false;String hash="";
            try(var c=open();var st=c.prepareStatement("SELECT password FROM "+quoted(table)+
                    " WHERE lower(realname)=lower(?) OR lower(username)=lower(?) LIMIT 1")){
                st.setString(1,name);st.setString(2,name);
                try(var rs=st.executeQuery()){if(rs.next()){hash=rs.getString(1);ok=verify(hash,plain);}}
            }catch(Exception ignored){}
            boolean result=ok;boolean found=!hash.isEmpty();
            src.getServer().execute(()->src.sendSuccess(()->Component.literal(found
                    ? (result?"Пароль подтверждён":"Пароль неверен")
                    : "Учётная запись не найдена"),false));
        });
        return 1;
    }
    private final Set<UUID> inFlight=new HashSet<>();
    private int login(ServerPlayer p,String plain){
        if(!required){p.sendSystemMessage(Component.literal("Авторизация не требуется"));return 0;}
        if(!ready){p.sendSystemMessage(Component.literal("Сервис входа временно недоступен"));return 0;}
        if(authenticated.contains(p.getUUID()))return 0;
        var server=p.level().getServer();
        var id=p.getUUID();
        String name=p.getGameProfile().name();
        if(authenticated.contains(id) || !inFlight.add(id))return 0;
        try{worker.execute(()->{
            try{
            boolean ok=false;
            try(var c=open();var st=c.prepareStatement("SELECT "+
                    "password FROM "+quoted(table)+" WHERE lower(realname)=lower(?) OR lower(username)=lower(?) LIMIT 1")){
                st.setString(1,name);st.setString(2,name);
                try(var rs=st.executeQuery()){ok=rs.next()&&verify(rs.getString(1),plain);}
            }catch(Exception e){ok=false;}
            boolean result=ok;
            server.execute(()->{
                if(server.getPlayerList().getPlayer(id)!=p || p.hasDisconnected())return;
                if(result){
                    authenticated.add(id);
                    me.copimine.fabric.event.RiftService.get().deliverPending(p);
                    p.removeEffect(MobEffects.SLOWNESS);
                    p.addEffect(new MobEffectInstance(MobEffects.SPEED,100,0,false,true));
                    p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                            net.minecraft.sounds.SoundSource.PLAYERS,1,1.4f);
                    p.sendSystemMessage(Component.literal("Вход выполнен."));
                }else p.sendSystemMessage(Component.literal("Неверный логин или пароль."));
            });
            }finally{server.execute(()->inFlight.remove(id));}
        });}catch(RejectedExecutionException full){
            inFlight.remove(id);p.sendSystemMessage(Component.literal("Сервис входа занят"));return 0;
        }
        return 1;
    }
    private int register(ServerPlayer p,String plain,String confirm){
        if(!required){p.sendSystemMessage(Component.literal("Авторизация не требуется"));return 0;}
        if(!ready){p.sendSystemMessage(Component.literal("Сервис входа временно недоступен"));return 0;}
        if(!plain.equals(confirm)||plain.length()<12||plain.length()>30){
            p.sendSystemMessage(Component.literal("Пароль 12..30 символов; подтверждение не совпадает."));return 0;
        }
        var server=p.level().getServer();
        var id=p.getUUID();
        String name=p.getGameProfile().name();
        if(authenticated.contains(id) || !inFlight.add(id))return 0;
        try{worker.execute(()->{
            try{
            boolean ok=false;
            try(var c=open()){
                try(var check=c.prepareStatement("SELECT 1 FROM "+quoted(table)+
                        " WHERE lower(realname)=lower(?) OR lower(username)=lower(?) LIMIT 1")){
                    check.setString(1,name);check.setString(2,name);
                    try(var rs=check.executeQuery()){if(rs.next()){server.execute(()->
                            p.sendSystemMessage(Component.literal("Аккаунт уже существует.")));return;}}
                }
                var hash=bcrypt(plain);
                try(var st=c.prepareStatement("INSERT INTO "+quoted(table)+
                        "(username,realname,password,isLogged,hasSession) VALUES(?,?,?,0,0)")){
                    st.setString(1,name);st.setString(2,name);
                    st.setString(3,hash);st.executeUpdate();ok=true;
                }
            }catch(Exception e){ok=false;}
            boolean result=ok;
            server.execute(()->{
                if(server.getPlayerList().getPlayer(id)!=p || p.hasDisconnected())return;
                if(result){authenticated.add(id);
                    me.copimine.fabric.event.RiftService.get().deliverPending(p);p.removeEffect(MobEffects.SLOWNESS);
                    p.sendSystemMessage(Component.literal("Регистрация завершена."));}
                else p.sendSystemMessage(Component.literal("Регистрация не подтверждена. Обратитесь к администратору."));
            });
            }finally{server.execute(()->inFlight.remove(id));}
        });}catch(RejectedExecutionException full){
            inFlight.remove(id);p.sendSystemMessage(Component.literal("Сервис входа занят"));return 0;
        }
        return 1;
    }

    private static boolean verify(String stored,String plain)throws Exception{
        if(stored==null||stored.isEmpty())return false;
        if(stored.startsWith("$2"))return bcryptCheck(stored,plain);
        if(stored.startsWith("$SHA$")){
            var parts=stored.split("\\$");
            if(parts.length==4){
                var digest=MessageDigest.getInstance("SHA-256");
                var expected=hexToBytes(parts[3]);
                for(String candidate:new String[]{parts[2]+plain,plain+parts[2],
                        parts[2]+hex(digest.digest(plain.getBytes(StandardCharsets.UTF_8)))}){
                    var bytes=digest.digest(candidate.getBytes(StandardCharsets.UTF_8));
                    if(MessageDigest.isEqual(bytes,expected))return true;
                }
                return false;
            }
        }
        if(stored.matches("[0-9a-fA-F]{64}")){
            var bytes=MessageDigest.getInstance("SHA-256").digest(plain.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(bytes,hexToBytes(stored));
        }
        return false;
    }
    private static byte[] hexToBytes(String value){
        var out=new byte[value.length()/2];
        for(int i=0;i<out.length;i++)out[i]=(byte)Integer.parseInt(value.substring(i*2,i*2+2),16);
        return out;
    }
    private static String hex(byte[] bytes){
        var out=new StringBuilder(bytes.length*2);
        for(byte b:bytes)out.append(String.format("%02x",b));
        return out.toString();
    }
    private static String bcrypt(String plain)throws Exception{
        var cl=load("jbcrypt-0.4.jar");
        var type=Class.forName("org.mindrot.jbcrypt.BCrypt",true,cl);
        return (String)type.getMethod("hashpw",String.class,String.class)
                .invoke(null,plain,type.getMethod("gensalt",int.class).invoke(null,12));
    }
    private static boolean bcryptCheck(String stored,String plain)throws Exception{
        var cl=load("jbcrypt-0.4.jar");
        var type=Class.forName("org.mindrot.jbcrypt.BCrypt",true,cl);
        return (Boolean)type.getMethod("checkpw",String.class,String.class).invoke(null,plain,stored);
    }
    private static URLClassLoader load(String name)throws Exception{
        Path lib=DIR.resolve("libs/"+name);
        if(Files.notExists(lib)){
            try(var in=AuthModule.class.getResourceAsStream("/META-INF/copimine-libs/"+name)){
                if(in==null)throw new IOException(name);
                Files.createDirectories(lib.getParent());
                Files.copy(in,lib,StandardCopyOption.REPLACE_EXISTING);
            }
        }
        return new URLClassLoader(new URL[]{lib.toUri().toURL()},AuthModule.class.getClassLoader());
    }
    private Connection open()throws SQLException{
        if(!ready)throw new SQLException("auth disabled");
        try{Class.forName("org.sqlite.JDBC");}catch(ClassNotFoundException ignored){}
        return DriverManager.getConnection(url,user,password);
    }
    private static String quoted(String table){
        if(!table.matches("[A-Za-z0-9_]{1,32}"))throw new IllegalArgumentException("invalid table");
        return table;
    }
    private void load(){
        try{
            if(Files.notExists(CONFIG)){
                Files.createDirectories(DIR);
                var p=new Properties();
                p.setProperty("enabled","false");
                p.setProperty("jdbcUrl","jdbc:sqlite:plugins/AuthMe/authme.db");
                p.setProperty("user","");p.setProperty("password","");
                p.setProperty("table","authme");
                try(var out=Files.newOutputStream(CONFIG)){p.store(out,"CopiMine Auth - disabled until copied DB verification");}
            }
            var p=new Properties();try(var in=Files.newInputStream(CONFIG)){p.load(in);}
            ready=Boolean.parseBoolean(p.getProperty("enabled","false"));
            required=ready;
            url=p.getProperty("jdbcUrl","");user=p.getProperty("user","");
            password=p.getProperty("password","");table=p.getProperty("table","authme");
            if(ready)ensureDrivers();
        }catch(IOException e){ready=false;e.printStackTrace();}
    }
    private static void ensureDrivers()throws IOException{
        try{Class.forName("org.sqlite.JDBC");}catch(ClassNotFoundException e){
            register("sqlite-jdbc-3.46.1.0.jar","org.sqlite.JDBC");
        }
        try{Class.forName("org.postgresql.Driver");}catch(ClassNotFoundException e){
            register("postgresql.jar","org.postgresql.Driver");
        }
    }
    private static void register(String jar,String className)throws IOException{
        try{
            var cl=load(jar);
            var driver=(Driver)Class.forName(className,true,cl).getDeclaredConstructor().newInstance();
            DriverManager.registerDriver(new DriverShim(driver));
        }catch(IOException e){throw e;}
        catch(Exception e){throw new IOException("Cannot load "+className,e);}
    }
    private static final class DriverShim implements Driver{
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