package me.copimine.fabric.anticheat;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Exercises production verification with generated fixture keys only. */
public final class LaunchAccessRegression {
    private static final long NONCE = 123456L;
    private static final long NOW = Instant.now().getEpochSecond();
    private static final byte[] MASTER = new byte[32];
    private static final String SHA = "c".repeat(64), NAME = "Fixture", PRINCIPAL = "fixture-account";
    private static final UUID ID = UUID.randomUUID();
    private static final List<String> MODS = List.of("copimine_rift@0.15.2");
    private static final int FLAGS = AntiCheatWire.FLAG_FROM_LAUNCHER;
    static { new java.security.SecureRandom().nextBytes(MASTER); }

    private static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    private static AntiCheatWire.Attest packet(String version, boolean owner, String ticket, int flags) {
        String key = owner
            ? LaunchAccess.deriveOwnerFor(MASTER, NAME, ID, PRINCIPAL, version, SHA, ticket)
            : LaunchAccess.deriveFor(MASTER, NAME, version, SHA, ticket);
        String sign = AntiCheatWire.sign(HexFormat.of().parseHex(key), NONCE, ID, flags,
            version, SHA.substring(0,16), List.of(), MODS);
        return new AntiCheatWire.Attest(NONCE, flags, version, SHA.substring(0,16), ticket+"."+sign, List.of(), MODS);
    }
    private static boolean accepted(AntiCheatWire.Attest p, long now) {
        return LaunchAccess.proof(MASTER,SHA,NAME,ID,p,now,false,PRINCIPAL).accepted();
    }
    public static void main(String[] args) throws Exception {
        String ticket = NOW + "." + UUID.randomUUID().toString().replace("-", "");
        for (String v : List.of("2.0.28", "2.0.29", "2.1.0", "3.0.0", "2.0.18")) {
            var owner = packet(v,true,ticket,FLAGS);
            var ordinary = packet(v,false,ticket,FLAGS);
            var o = LaunchAccess.proof(MASTER,SHA,NAME,ID,owner,NOW,false,PRINCIPAL);
            var n = LaunchAccess.proof(MASTER,SHA,NAME,ID,ordinary,NOW,false,PRINCIPAL);
            check(o.accepted() && o.owner(), "valid current/future site-signed owner: "+v);
            check(n.accepted() && !n.owner(), "valid ordinary site-signed proof: "+v);
        }
        for (String v : List.of("2.0.17","1.99.99","2.0","2.0.28-beta","x.0.28","2..28","2.0.9999999999999999999")) {
            check(!accepted(packet(v,false,ticket,FLAGS),NOW), "invalid or pre-broker version: "+v);
        }
        var good = packet("2.0.28",true,ticket,FLAGS);
        var badVersion = new AntiCheatWire.Attest(NONCE, FLAGS,"2.0.29",good.coreShaPrefix(),good.hmacHex(),List.of(),MODS);
        check(!accepted(badVersion,NOW),"version substitution");
        var badNonce = new AntiCheatWire.Attest(NONCE+1, FLAGS,good.launcherVersion(),good.coreShaPrefix(),good.hmacHex(),List.of(),MODS);
        check(!accepted(badNonce,NOW),"nonce substitution");
        String signed=good.hmacHex();
        String wrongMac=signed.substring(0,signed.length()-1)+(signed.endsWith("0")?"1":"0");
        var badSignature = new AntiCheatWire.Attest(NONCE, FLAGS,good.launcherVersion(),good.coreShaPrefix(),wrongMac,List.of(),MODS);
        check(!accepted(badSignature,NOW),"wrong signature");
        check(!LaunchAccess.proof(MASTER,"e".repeat(64),NAME,ID,good,NOW,false,PRINCIPAL).accepted(),"wrong core");
        check(!LaunchAccess.proof(MASTER,SHA,"Other",ID,good,NOW,false,PRINCIPAL).accepted(),"wrong nickname");
        check(!LaunchAccess.proof(MASTER,SHA,NAME,UUID.randomUUID(),good,NOW,false,PRINCIPAL).accepted(),"wrong UUID");
        check(!LaunchAccess.proof(MASTER,SHA,NAME,ID,good,NOW,false,"other-principal").accepted(),"wrong principal");
        check(!accepted(good,NOW+LaunchAccess.VALID_SECONDS+1),"expired ticket");
        check(!accepted(good,NOW-31),"future ticket");
        check(!accepted(packet("2.0.28",false,ticket,0),NOW),"missing launcher flag");

        // Test actual durable receipt consumption in isolated working directory.
        check(!java.nio.file.Files.exists(java.nio.file.Path.of("config/copimine/launch-receipts.tsv")), "isolated receipt fixture required");
        Method load=LaunchAccess.class.getDeclaredMethod("loadReceipts");load.setAccessible(true);
        Method consume=LaunchAccess.class.getDeclaredMethod("consume",String.class,long.class);consume.setAccessible(true);
        load.invoke(null);
        check((boolean)consume.invoke(null,signed,NOW),"first use");
        check(!(boolean)consume.invoke(null,signed,NOW),"duplicate use");
        load.invoke(null);
        check(!(boolean)consume.invoke(null,signed,NOW),"duplicate after reload");
        System.out.println("LAUNCH_ACCESS_REGRESSION PASS signed current/future, rejects lower/malformed/tampered/expired/replay");
    }
}
