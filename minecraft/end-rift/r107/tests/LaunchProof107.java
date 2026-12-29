package me.copimine.fabric.anticheat;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
public final class LaunchProof107{
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  byte[] master=new byte[32];new java.security.SecureRandom().nextBytes(master);
  String sha="c".repeat(64), ticket="1800000000."+"a".repeat(32);
  String name="SyntheticPlayer", principal="immutable_fixture_id", version="2.0.17";
  UUID id=UUID.nameUUIDFromBytes(("OfflinePlayer:"+name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
  var mods=List.of("copimine_rift@0.15.2");
  var signedOwner=AntiCheatWire.sign(HexFormat.of().parseHex(LaunchAccess.deriveOwner(master,name,id,principal,sha,ticket)),123,id,4,version,sha.substring(0,16),List.of(),mods);
  var signedOrd=AntiCheatWire.sign(HexFormat.of().parseHex(LaunchAccess.derive(master,name,sha,ticket)),123,id,4,version,sha.substring(0,16),List.of(),mods);
  var p=new AntiCheatWire.Attest(123,4,version,sha.substring(0,16),ticket+"."+signedOwner,List.of(),mods);
  var o=new AntiCheatWire.Attest(123,4,version,sha.substring(0,16),ticket+"."+signedOrd,List.of(),mods);
  var ok=LaunchAccess.proof(master,sha,name,id,p,1800000001L,false,principal);check(ok.accepted()&&ok.owner());
  var ord=LaunchAccess.proof(master,sha,name,id,o,1800000001L,false,principal);check(ord.accepted()&&!ord.owner());
  check(!LaunchAccess.proof(master,sha,name,id,p,1800000001L,false,"other").accepted());
  check(!LaunchAccess.proof(master,sha,name,id,p,1800000001L,false,null).accepted());
  check(!LaunchAccess.proof(master,sha,"Other",id,p,1800000001L,false,principal).accepted());
  check(!LaunchAccess.proof(master,sha,name,UUID.randomUUID(),p,1800000001L,false,principal).accepted());
  check(!LaunchAccess.proof(master,sha,name,id,p,1800007201L,false,principal).accepted());
  check(!LaunchAccess.proof(master,"d".repeat(64),name,id,p,1800000001L,false,principal).accepted());
  var wrong=new AntiCheatWire.Attest(124,4,version,sha.substring(0,16),ticket+"."+signedOwner,List.of(),mods);
  check(!LaunchAccess.proof(master,sha,name,id,wrong,1800000001L,false,principal).accepted());
  var old=new AntiCheatWire.Attest(123,4,"2.0.16",sha.substring(0,16),ticket+"."+signedOwner,List.of(),mods);
  check(!LaunchAccess.proof(master,sha,name,id,old,1800000001L,false,principal).accepted());
  var older=new AntiCheatWire.Attest(123,4,"2.0.15",sha.substring(0,16),ticket+"."+signedOwner,List.of(),mods);
  check(!LaunchAccess.proof(master,sha,name,id,older,1800000001L,false,principal).accepted());
  System.out.println("LAUNCH_PROOF_107 PASS 11 signed principal, replay nonce, expiry/previous version/alternate account binding checks");
 }
}
