package me.copimine.dungeon;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import me.copimine.dungeon.domain.Cuboid;
import me.copimine.dungeon.editor.EditorPermissions;
import me.copimine.dungeon.runtime.DungeonRuntime;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.Plugin;

/** Independent of draft room publication. Selections are durable and world-specific. */
public final class DungeonAreas implements Listener {
    private static final String TRACK = "copimineclient:score/dungeon";
    private record Area(String world, Cuboid box) {
        boolean contains(Location at) {
            return at.getWorld()!=null && world.equals(at.getWorld().getName())
                    && box.contains(at.getBlockX(), at.getBlockY(), at.getBlockZ());
        }
    }
    private final CopiMineDungeon plugin;
    private final DungeonRuntime runtime;
    private final Path file;
    private final Map<String,Area> areas = new LinkedHashMap<>();
    private final Map<UUID,Long> next = new HashMap<>();
    private boolean music = true;
    private boolean released;

    public void visit(String world, java.util.function.BiConsumer<String,Cuboid> visitor) {
        areas.forEach((name,area) -> {
            if (area.world().equals(world)) visitor.accept(name,area.box());
        });
    }

    DungeonAreas(CopiMineDungeon plugin, DungeonRuntime runtime) {
        this.plugin=plugin;
        this.runtime=runtime;
        file=plugin.getDataFolder().toPath().resolve("protected-areas.yml");
        if (Files.exists(file)) {
            var cfg=new YamlConfiguration();
            try {
                cfg.load(file.toFile());
                music=cfg.getBoolean("music",true);
                var group=cfg.getConfigurationSection("areas");
                if(group!=null) for(String key:group.getKeys(false)) {
                    String world=Objects.requireNonNull(group.getString(key+".world"));
                    List<Integer> c=group.getIntegerList(key+".bounds");
                    if(c.size()!=6) throw new IllegalArgumentException(key);
                    areas.put(key,new Area(world,Cuboid.of(c.get(0),c.get(1),c.get(2),c.get(3),c.get(4),c.get(5))));
                }
            } catch(Exception e) { throw new IllegalStateException("Cannot load "+file,e); }
        }
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,this::update,1L,10L);
    }

    private boolean commit(CommandSender sender, Map<String,Area> proposed, boolean enabled) {
        var cfg=new YamlConfiguration();
        cfg.set("music",enabled);
        proposed.forEach((key,area)->{
            Cuboid b=area.box();
            cfg.set("areas."+key+".world",area.world());
            cfg.set("areas."+key+".bounds",List.of(b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ()));
        });
        try {
            Path tmp=file.resolveSibling(file.getFileName()+".tmp");
            cfg.save(tmp.toFile());
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
        } catch(IOException failure) {
            plugin.getLogger().warning("Dungeon area save failed: "+failure);
            sender.sendMessage("Не удалось сохранить настройки. Изменения отменены.");
            return false;
        }
        areas.clear();
        areas.putAll(proposed);
        music=enabled;
        update();
        return true;
    }

    public List<String> options(CommandSender sender,String[] args) {
        if(!sender.hasPermission(EditorPermissions.ADMIN)) return List.of();
        if(args.length==1) return List.of("protect","music");
        if(args[0].equalsIgnoreCase("protect"))
            return args.length==2 ? List.of("add","show","remove","list") :
                    args.length==3 ? List.copyOf(areas.keySet()) : List.of();
        return args.length==2 && args[0].equalsIgnoreCase("music") ?
                List.of("on","off","toggle","status") : List.of();
    }

    public void command(CommandSender sender,String[] args) {
        if(!sender.hasPermission(EditorPermissions.ADMIN)) {sender.sendMessage("Нужны права администратора данжа.");return;}
        String action=args.length>1 ? args[1].toLowerCase(Locale.ROOT) : "";
        var proposed=new LinkedHashMap<>(areas);
        if(args[0].equalsIgnoreCase("music")) {
            if(args.length>2 || !List.of("","status","on","off","toggle").contains(action)) {
                sender.sendMessage("/cmdungeon music on|off|toggle|status"); return;
            }
            if(!action.isEmpty() && !action.equals("status")
                    && !commit(sender,proposed,action.equals("toggle")?!music:action.equals("on"))) return;
            sender.sendMessage("Музыка данжа "+(music?"включена":"выключена"));return;
        }
        if(action.equals("list") || action.isEmpty()) {
            sender.sendMessage("Области "+areas.size()+" · "+(released?"Край открыт":"защита активна"));
            areas.forEach((key,a)->sender.sendMessage(key+" · "+a.world()+" "+a.box().describe()));
            return;
        }
        if(args.length!=3 || !args[2].matches("[a-zA-Z0-9_-]{1,64}")) {
            sender.sendMessage("/cmdungeon protect add|show|remove <id>");return;
        }
        String id=args[2];
        Area area=areas.get(id);
        if(action.equals("remove")) {
            if(proposed.remove(id)==null) {sender.sendMessage("Неизвестная область.");return;}
            if(commit(sender,proposed,music)) sender.sendMessage("Защита снята с "+id);
            return;
        }
        if(!(sender instanceof Player p)) {sender.sendMessage("Нужен игрок с жезлом.");return;}
        var session=plugin.sessions().session(p.getUniqueId());
        if(session==null) {sender.sendMessage("Откройте жезл строителя.");return;}
        if(action.equals("add")) {
            if(area!=null) {sender.sendMessage("Область уже существует. Выберите другое имя.");return;}
            Cuboid box=session.selection();
            if(box==null || !p.getWorld().getName().equals(session.world())
                    || box.minY()<p.getWorld().getMinHeight() || box.maxY()>=p.getWorld().getMaxHeight()) {
                sender.sendMessage("Выделите два угла в пределах высоты текущего мира.");return;
            }
            proposed.put(id,new Area(session.world(),box));
            if(commit(sender,proposed,music)) sender.sendMessage("Сохранена область "+id+" · "+box.describe());
        } else if(action.equals("show") && area!=null && area.world().equals(p.getWorld().getName())) {
            Cuboid box=area.box();
            session.setWorld(area.world());
            session.setCorner1(box.minX(),box.minY(),box.minZ());
            session.setCorner2(box.maxX(),box.maxY(),box.maxZ());
            session.setOverlayVisible(true);
            sender.sendMessage(id+" · "+box.describe());
        } else sender.sendMessage("Проверьте название области и мир. /cmdungeon protect list");
    }

    private boolean contains(Location at) {
        for(Area a:areas.values()) if(a.contains(at)) return true;
        return false;
    }

    private void update() {
        Plugin event=Bukkit.getPluginManager().getPlugin("CopiMineEndEvent");
        released=false;
        java.lang.reflect.Method score=null;
        if(event!=null && event.isEnabled()) try {
            released=Boolean.TRUE.equals(event.getClass().getMethod("dungeonProtectionReleased").invoke(event));
            score=event.getClass().getMethod("ownsEventMusic",Player.class);
        } catch(ReflectiveOperationException ignored) { /* closed until the event reports victory */ }
        long now=System.nanoTime();
        for(Player player:Bukkit.getOnlinePlayers()) {
            UUID id=player.getUniqueId();
            Location at=player.getLocation();
            boolean play=music && !player.isDead() && (contains(at)||runtime.containsPublishedRoom(at));
            if(play && score!=null) try {
                play=!Boolean.TRUE.equals(score.invoke(event,player));
            } catch(ReflectiveOperationException ignored) {play=false;}
            if(!play) {stop(player); continue;}
            if(next.containsKey(id) && now-next.get(id)<0) continue;
            player.stopSound(TRACK,SoundCategory.MUSIC);
            player.playSound(at,TRACK,SoundCategory.MUSIC,.58F,1F);
            next.put(id,now+72_000_000_000L);
        }
    }

    private void stop(Player player) {
        if(next.remove(player.getUniqueId())!=null) player.stopSound(TRACK,SoundCategory.MUSIC);
    }
    void close() {Bukkit.getOnlinePlayers().forEach(this::stop);}
    private boolean locked(Block block) {return !released && !areas.isEmpty() && contains(block.getLocation());}

    @EventHandler public void quit(PlayerQuitEvent e) {next.remove(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void broken(BlockBreakEvent e) {if(locked(e.getBlock())) e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void placed(BlockPlaceEvent e) {if(locked(e.getBlockPlaced())) e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void blast(EntityExplodeEvent e) {e.blockList().removeIf(this::locked);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void blast(BlockExplodeEvent e) {e.blockList().removeIf(this::locked);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void burn(BlockBurnEvent e) {if(locked(e.getBlock())) e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void mob(EntityChangeBlockEvent e) {if(locked(e.getBlock())) e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void flow(BlockFromToEvent e) {if(locked(e.getToBlock())) e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void extend(BlockPistonExtendEvent e) {
        if(locked(e.getBlock()) || e.getBlocks().stream().anyMatch(b->locked(b)||locked(b.getRelative(e.getDirection())))) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void retract(BlockPistonRetractEvent e) {
        if(locked(e.getBlock()) || e.getBlocks().stream().anyMatch(b->locked(b)||locked(b.getRelative(e.getDirection())))) e.setCancelled(true);
    }
}
