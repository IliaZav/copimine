package me.copimine.fabric.anticheat;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;

/**
 * Immutable Supreme Administrators of CopiMine.
 * Rules enforced across server, ban lists, anti-cheat, launcher, and website:
 *  1. Strictly UNBANNABLE by any command, anti-cheat, GrimAC, or web admin action.
 *  2. Utility mods (Freecam, Litematica, Minimap, etc.) are permitted (server anti-xray still protects ores).
 *  3. Serious cheats (SEVERE_CHEAT + behavioral hacks) are STILL actively caught and KICKED (never banned)
 *     so Supreme Admins can live-test anti-cheat enforcement.
 */
public final class SupremeAdmins {
    /*
     * No trust-on-first-use or name-derived UUID default. Operators provision this server-only
     * variable after separately verifying both existing linked account records and game logins.
     * Format: UUID=registeredGameLogin,UUID=registeredGameLogin. Never accepted from packets.
     * A malformed list disables the complete override, not just the malformed item.
     */
    /** OfflinePlayer name IDs use v3. A typed-in name-derived ID is not a trusted external identity. */
    public static boolean validProvisionedUuid(UUID id){return id!=null && id.variant()==2 && (id.version()==3||id.version()==4||id.version()==7);}
    private static boolean linkedId(UUID id,String exactLogin){
        return validProvisionedUuid(id) && (id.version()!=3 || id.equals(UUID.nameUUIDFromBytes(("OfflinePlayer:"+exactLogin).getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    }
    private static java.util.Map<UUID,String> readTrusted(String raw) {
        if(raw==null||raw.isBlank()) return java.util.Map.of();
        String[] parts=raw.split(",",-1);
        if(parts.length!=2)return java.util.Map.of();
        var result=new java.util.HashMap<UUID,String>();var names=new java.util.HashSet<String>();
        try{
            for(String part:parts){
                String[] pair=part.trim().split("=",-1);
                if(pair.length!=2||!pair[1].matches("[A-Za-z0-9_]{3,16}"))return java.util.Map.of();
                UUID id=UUID.fromString(pair[0]);String name=pair[1].toLowerCase(Locale.ROOT);
                if(!linkedId(id,pair[1])||!id.toString().equalsIgnoreCase(pair[0])||result.put(id,name)!=null||!names.add(name))return java.util.Map.of();
            }
            if(!names.equals(Set.of("sudokilldash9","alvarez_227"))) return java.util.Map.of();
            return java.util.Map.copyOf(result);
        }catch(IllegalArgumentException ex){return java.util.Map.of();}
    }
    private static final java.util.Map<UUID,String> configuredNames=readTrusted(System.getenv("COPIMINE_VERIFIED_OWNERS"));
    private static java.util.Map<UUID,String> readPrincipals(String raw){
        if(configuredNames.size()!=2||raw==null)return java.util.Map.of();
        var out=new java.util.HashMap<UUID,String>();var principals=new java.util.HashSet<String>();
        try{
            for(String item:raw.split(",",-1)){
                String[] row=item.split(":",-1);
                if(row.length!=3||!row[0].matches("[A-Za-z0-9_-]{1,100}")||!Set.of("owner","admin","moderator").contains(row[2]))return java.util.Map.of();
                UUID id=UUID.fromString(row[1]);if(!validProvisionedUuid(id)||!principals.add(row[0]))return java.util.Map.of();
                if(configuredNames.containsKey(id)){
                    if(!Set.of("owner","admin").contains(row[2])||out.put(id,row[0])!=null)return java.util.Map.of();
                }
            }
        }catch(IllegalArgumentException ex){return java.util.Map.of();}
        return out.size()==2?java.util.Map.copyOf(out):java.util.Map.of();
    }
    private static final java.util.Map<UUID,String> PRINCIPALS=readPrincipals(System.getenv("COPIMINE_BRIDGE_PRINCIPALS"));
    private static final java.util.Map<UUID,String> VERIFIED=PRINCIPALS.size()==2?configuredNames:java.util.Map.of();
    static String boundPrincipal(UUID id,String name){
        String n=VERIFIED.get(id);
        return n!=null&&n.equalsIgnoreCase(name)?PRINCIPALS.get(id):null;
    }
    public static final Set<String> NAMES_LOWER=Set.copyOf(VERIFIED.values());
    public static final Set<UUID> UUIDS=VERIFIED.keySet();

    private SupremeAdmins() {}

    // Display-only helper for UI labels, never an authorization check.
    public static boolean isSupremeName(String name) {
        return name != null && NAMES_LOWER.contains(name.trim().toLowerCase(Locale.ROOT));
    }

    public static boolean isSupremeUuid(UUID uuid) {
        return uuid != null && UUIDS.contains(uuid);
    }

    public static boolean isSupreme(NameAndId user) {
        if (user == null) return false;
        return isSupremeUuid(user.id());
    }

    public static boolean isSupreme(ServerPlayer player) {
        if (player == null) return false;
        String login=VERIFIED.get(player.getUUID());
        return login!=null && login.equalsIgnoreCase(player.getGameProfile().name()) && hasVerifiedSession(player) && ServerAntiCheat.ownerAttested(player);
    }

    /** Privileged actions require the actual signed-in CopiMine session; a display name or offline UUID is insufficient.
     * Synthetic fixtures and authentication-disabled deployments intentionally fail closed. */
    public static boolean hasVerifiedSession(ServerPlayer p) {
        if(p==null || p.connection==null) return false;
        return me.copimine.fabric.auth.AuthModule.required()
            && me.copimine.fabric.auth.AuthModule.isAuthenticated(p)
            && p.level().getServer().getPlayerList().getPlayer(p.getUUID())==p;
    }

    /** Compatibility entry points. A network address identifies a connection, never an owner. */
    public static void recordIp(String ignored) {}
    public static boolean isProtectedIp(String ignored) {return false;}
}
