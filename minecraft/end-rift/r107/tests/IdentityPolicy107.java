package me.copimine.fabric.anticheat;
import java.util.UUID;
import net.minecraft.server.players.NameAndId;
/** Policy unit test, not a connection test. No network or player session is created. */
public final class IdentityPolicy107 {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    public static void main(String[] args) {
        UUID other=UUID.fromString("7526878a-301a-4da9-be03-45360c19a41e");
        check(SupremeAdmins.UUIDS.size()==Integer.parseInt(args[0]),"only pre-verified owner bindings");
        check(!SupremeAdmins.isSupreme(new NameAndId(other,"Alvarez_227")),"display name is not an authenticated principal");
        check(!SupremeAdmins.isSupreme((NameAndId)null),"null not privileged");
        for(UUID u:SupremeAdmins.UUIDS)check(SupremeAdmins.isSupreme(new NameAndId(u,"Renamed")),"ban-record lookup follows exact principal");
        System.out.println("IDENTITY_POLICY_107 PASS");
    }
}