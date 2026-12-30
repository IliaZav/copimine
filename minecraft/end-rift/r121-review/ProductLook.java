package me.copimine.fabric.brew;
import me.copimine.fabric.narcotics.NarcoticsModule;
import me.copimine.fabric.narcotics.ElixirQuality;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
/** Pure display. Use the same signed/read quality as the gameplay implementation. No batch mutation. */
public final class ProductLook{
 private ProductLook(){}
 public static Component name(ItemStack s){
  if(!(s.getItem() instanceof NarcoticsModule.DrugItem d))return null;
  double q=Math.clamp(ElixirQuality.read(s,d.id()),0,100)/100d;
  // Muted copper -> gold -> pale jade. No labels or new rarity thresholds.
  int[] a=q<.5?new int[]{179,152,132}:new int[]{227,195,118};
  int[] b=q<.5?new int[]{227,195,118}:new int[]{138,225,171};double t=q<.5?q*2:(q-.5)*2;
  int rgb=0;for(int j=0;j<3;j++)rgb=rgb<<8|(int)Math.round(a[j]+(b[j]-a[j])*t);
  int color=rgb;return Component.literal(NarcoticsModule.nameOf(d.id())).withStyle(style->style.withColor(color).withItalic(false));
 }
 public static ItemStack finish(ItemStack s){var label=name(s);if(label!=null){s.remove(DataComponents.LORE);s.set(DataComponents.CUSTOM_NAME,label);}return s;}
 public static void fuel(BrewLabModule owner,ServerLevel world,BlockPos pos,byte event,int tint,float intensity,int facing){
  world.sendParticles(ParticleTypes.SMALL_FLAME,pos.getX()+.5,pos.getY()+1.03,pos.getZ()+.5,4,.15,.07,.15,.012);
 }
}
