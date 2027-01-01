package me.copimine.fabric.anticheat;

import java.nio.file.*;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

final class LaunchAccess {
    // Default only for fixture/helper derivation. Production verifies the version signed in each ticket.
    static final String VERSION = "2.0.28";

    // The site issues HMAC tickets ONLY for the active launcher and active mod SHA
    // and already requires the broker-capable protocol floor 2.0.18.
    // Avoid pinning a patch number inside the game JAR: signed version+JAR hash,
    // timestamp, nonce, account identity and persistent single-use receipts are still required.
    private static boolean supported(String version) {
        if (version == null || !version.matches("[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}")) return false;
        String[] parts = version.split("\\.");
        int major = Integer.parseInt(parts[0]), minor = Integer.parseInt(parts[1]), patch = Integer.parseInt(parts[2]);
        return major > 2 || (major == 2 && (minor > 0 || patch >= 18));
    }
    static final long VALID_SECONDS = 300;
    private static volatile byte[] root;
    static String core;
    private static final java.util.Map<String,Long> used = new java.util.HashMap<>();
    private static final Path RECEIPTS = Path.of("config/copimine/launch-receipts.tsv");
    private static synchronized void loadReceipts() throws java.io.IOException {
        used.clear(); long now=java.time.Instant.now().getEpochSecond();
        Files.createDirectories(RECEIPTS.getParent());
        if(Files.isRegularFile(RECEIPTS)) {
            for(String line:Files.readAllLines(RECEIPTS)) {
                String[] parts=line.split("\t",-1);
                if(parts.length!=2||!parts[0].matches("[0-9a-f]{64}"))throw new java.io.IOException("invalid receipt");
                long expiry=Long.parseLong(parts[1]);
                if(expiry>=now)used.put(parts[0],expiry);
            }
        }
        Path tmp=RECEIPTS.resolveSibling("launch-receipts.tmp");
        StringBuilder text=new StringBuilder();used.forEach((k,v)->text.append(k).append('\t').append(v).append('\n'));
        Files.writeString(tmp,text,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING,StandardOpenOption.SYNC);
        Files.move(tmp,RECEIPTS,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    private static synchronized boolean consume(String signed,long now) {
        try {
            String ticket=signed.substring(0,43);
            String key=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(ticket.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
            used.entrySet().removeIf(e->e.getValue()<now);
            if(Files.size(RECEIPTS)>1024*1024)loadReceipts();
            if(used.containsKey(key))return false;
            long expiry=Long.parseLong(ticket.substring(0,10))+VALID_SECONDS+30;
            Files.writeString(RECEIPTS,key+"\t"+expiry+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND,StandardOpenOption.SYNC);
            used.put(key,expiry);return true;
        }catch(Exception e){System.err.println("COPIMINE_PLAY_RECEIPT_UNAVAILABLE");return false;}
    }

    static void load() {
        try {
            Path jar = net.fabricmc.loader.api.FabricLoader.getInstance()
                    .getModContainer("copimine_rift").orElseThrow().getOrigin().getPaths().getFirst();
            String sha = BlacklistRules.sha256Hex(jar).toLowerCase(Locale.ROOT);
            if (!sha.matches("[a-f0-9]{64}")) throw new IllegalStateException();
            byte[] data = Files.readAllBytes(Path.of(System.getProperty("copimine.play.path", "/etc/copimine-play/game.key")));
            if (data.length != 32) throw new IllegalStateException();
            loadReceipts();
            core = sha;
            root = data;
            System.out.println("COPIMINE_PLAY_READY");
        } catch (Exception ex) {
            root = null;
            System.err.println("COPIMINE_PLAY_UNAVAILABLE real connections denied");
        }
    }

    static String derive(byte[] master, String name, String sha, String ticket) {
        return deriveFor(master,name,VERSION,sha,ticket);
    }
    static String deriveFor(byte[] master, String name, String version, String sha, String ticket) {
        return AntiCheatWire.mac(master, "play1|" + name + "|" + version + "|" + sha + "|" + ticket);
    }

    private static final java.util.concurrent.ConcurrentMap<UUID,String> acceptedTickets=new java.util.concurrent.ConcurrentHashMap<>();
    static String acceptedTicket(UUID id){return acceptedTickets.get(id);}
    static void clearAcceptedTicket(UUID id){acceptedTickets.remove(id);}
    record Proof(boolean accepted, boolean owner) {}
    static String deriveOwner(byte[] master, String name, UUID id, String principal, String sha, String ticket) {
        return deriveOwnerFor(master,name,id,principal,VERSION,sha,ticket);
    }
    static String deriveOwnerFor(byte[] master, String name, UUID id, String principal, String version, String sha, String ticket) {
        return AntiCheatWire.mac(master, "play2|" + name + "|" + id + "|" + principal + "|" + version + "|" + sha + "|" + ticket);
    }
    static Proof proof(String name, UUID id, AntiCheatWire.Attest packet, long now, boolean joined) {
        Proof result=proof(root, core, name, id, packet, now, joined, SupremeAdmins.boundPrincipal(id,name));
        if(result.accepted() && !joined && !consume(packet.hmacHex(),now))return new Proof(false,false);
        if(result.accepted() && !joined){try {acceptedTickets.put(id,HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(packet.hmacHex().substring(0,43).getBytes(java.nio.charset.StandardCharsets.US_ASCII))));} catch(Exception e){return new Proof(false,false);}}
        return result;
    }
    static Proof proof(byte[] master, String sha, String name, UUID id,
                       AntiCheatWire.Attest packet, long now, boolean joined, String principal) {
        String signed = packet.hmacHex();
        if (master == null || sha == null || !sha.matches("[0-9a-f]{64}") || signed == null || !signed.matches("[0-9]{10}\\.[0-9a-f]{32}\\.[0-9a-f]{64}")
                || (packet.flags() & AntiCheatWire.FLAG_FROM_LAUNCHER) == 0
                || !supported(packet.launcherVersion()) || !sha.substring(0, 16).equals(packet.coreShaPrefix())) return new Proof(false,false);
        long age = now - Long.parseLong(signed.substring(0, 10));
        if (age < -30 || (!joined && age > VALID_SECONDS)) return new Proof(false,false);
        String ticket=signed.substring(0,43);
        if (principal!=null && !principal.isBlank()){
            byte[] owner=HexFormat.of().parseHex(deriveOwnerFor(master,name,id,principal,packet.launcherVersion(),sha,ticket));
            if (verify(owner,id,packet,signed))return new Proof(true,true);
        }
        byte[] key=HexFormat.of().parseHex(deriveFor(master,name,packet.launcherVersion(),sha,ticket));
        return new Proof(verify(key,id,packet,signed),false);
    }
    private static boolean verify(byte[] key, UUID id, AntiCheatWire.Attest packet, String signed){
        return AntiCheatWire.verify(key, packet.nonce(), id, packet.flags(), packet.launcherVersion(),
            packet.coreShaPrefix(), packet.findings(), packet.modSummary(), signed.substring(44));
    }
    // Existing tests and diagnostics call the unprivileged comparator directly.
    static boolean accepts(byte[] master,String sha,String name,UUID id,AntiCheatWire.Attest packet,long now,boolean joined){
        return proof(master,sha,name,id,packet,now,joined,null).accepted();
    }
}
