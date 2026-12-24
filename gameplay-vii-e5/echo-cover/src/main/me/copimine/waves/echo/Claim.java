package me.copimine.waves.echo;
import java.util.UUID;
/** Canonical identity independent of JVM/map: a cloned block or a later replacement never inherits a removal command. */
public record Claim(long generation,String dimension,long position,UUID actor,UUID owner,UUID nonce,long planted,long expires){
 public Claim{
  if(generation<=0||dimension==null||dimension.length()>160||dimension.indexOf(':')<=0||actor==null||owner==null||nonce==null||actor.equals(owner)||planted<0||expires<=planted||expires-planted>100)throw new IllegalArgumentException("Invalid temporary duel claim");
 }
 public boolean at(String actualDimension,long actualPos){return position==actualPos&&dimension.equals(actualDimension);}
 public boolean sameBlock(String actualDimension,long actualPos,Claim current){return this.equals(current)&&at(actualDimension,actualPos);}
 public boolean stale(long generationNow,long tick,boolean participantsPresent){return generation!=generationNow||tick<planted||tick>=expires||!participantsPresent;}
 public boolean safeBreakingAge(long now){return now-planted>=10;}
}
