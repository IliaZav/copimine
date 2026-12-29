package me.copimine.fabric.anticheat;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
public final class LaunchProof115 {
 static void check(boolean ok,String context){if(!ok)throw new AssertionError(context);}
 public static void main(String[] args){
  byte[] master=new byte[32];new java.security.SecureRandom().nextBytes(master);
  String sha="c".repeat(64), ticket="1800000000."+"a".repeat(32), name="SyntheticFixture", principal="fixture-id";
  UUID id=UUID.randomUUID();var mods=List.of("copimine_rift@0.15.2");
  for(String version:List.of("2.0.17","2.0.18")) {
   String ownerKey=LaunchAccess.deriveOwnerFor(master,name,id,principal,version,sha,ticket),ordKey=LaunchAccess.deriveFor(master,name,version,sha,ticket);
   String ownerSig=AntiCheatWire.sign(HexFormat.of().parseHex(ownerKey),123,id,4,version,sha.substring(0,16),List.of(),mods);
   String ordSig=AntiCheatWire.sign(HexFormat.of().parseHex(ordKey),123,id,4,version,sha.substring(0,16),List.of(),mods);
   var owner=new AntiCheatWire.Attest(123,4,version,sha.substring(0,16),ticket+"."+ownerSig,List.of(),mods);
   var ordinary=new AntiCheatWire.Attest(123,4,version,sha.substring(0,16),ticket+"."+ordSig,List.of(),mods);
   var ok=LaunchAccess.proof(master,sha,name,id,owner,1800000001L,false,principal);check(ok.accepted()&&ok.owner(),version+" owner");
   var ord=LaunchAccess.proof(master,sha,name,id,ordinary,1800000001L,false,principal);check(ord.accepted()&&!ord.owner(),version+" ordinary");
   check(!LaunchAccess.proof(master,sha,name,id,owner,1800000001L,false,null).accepted(),"missing principal");
   check(!LaunchAccess.proof(master,sha,"Other",id,owner,1800000001L,false,principal).accepted(),"wrong nickname");
   check(!LaunchAccess.proof(master,sha,name,UUID.randomUUID(),owner,1800000001L,false,principal).accepted(),"wrong UUID");
   check(!LaunchAccess.proof(master,sha,name,id,owner,1800007201L,false,principal).accepted(),"expired");
   check(!LaunchAccess.proof(master,"f".repeat(64),name,id,owner,1800000001L,false,principal).accepted(),"wrong core");
   for(String v:List.of("2.0.16","2.0.15",version.equals("2.0.18")?"2.0.17":"2.0.18")) {
    var tamper=new AntiCheatWire.Attest(123,4,v,sha.substring(0,16),ticket+"."+ownerSig,List.of(),mods);
    check(!LaunchAccess.proof(master,sha,name,id,tamper,1800000001L,false,principal).accepted(),"version substitution");
   }
  }
  System.out.println("LAUNCH_PROOF_115 PASS both exact approved versions; rejects tamper, stale, wrong identity, wrong core, previous versions; no role escalation");
 }
}
