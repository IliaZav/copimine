package me.copimine.fabric.brew;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Palette, Russian labels, fuel weights, heat-source profiles, and item classifications for the vanilla brewing lab. */
public final class BrewPalette {
    private BrewPalette() {}

    public static final String RAW_ID = "raw_brew";
    public static final String ZHUZEVO_ID = "zhuzevo";

    public static final byte HEAT_NONE = 0;
    public static final byte HEAT_FIRE = 1;
    public static final byte HEAT_CAMPFIRE = 2;
    public static final byte HEAT_FURNACE = 3;
    public static final byte HEAT_MAGMA = 4;
    public static final byte HEAT_LAVA = 5;

    public static byte heatSourceKind(BlockState s) {
        if (s == null) return HEAT_NONE;
        if (s.is(Blocks.MAGMA_BLOCK)) return HEAT_MAGMA;
        if (s.is(Blocks.LAVA)) return HEAT_LAVA;
        if (s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)) return HEAT_CAMPFIRE;
        if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.SOUL_SAND) || s.is(Blocks.SOUL_SOIL)) return HEAT_FIRE;
        if (BrewGraph.isFurnaceBlock(s)) return HEAT_FURNACE;
        return HEAT_NONE;
    }

    public static String heatSourceLabel(byte kind) {
        return switch (kind) {
            case HEAT_MAGMA -> "Магма";
            case HEAT_LAVA -> "Лава";
            case HEAT_CAMPFIRE -> "Костёр";
            case HEAT_FIRE -> "Огонь";
            case HEAT_FURNACE -> "Печь";
            default -> "Нет жара";
        };
    }

    /** Heat-core charge restored (0..1) when refueling a specific heat source type. */
    public static float heatChargeGain(byte kind, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0f;
        Item it = stack.getItem();
        if (kind == HEAT_MAGMA || kind == HEAT_LAVA) {
            if (it == Items.LAVA_BUCKET) return 1.00f;
            if (it == Items.MAGMA_CREAM) return 0.35f;
            return 0f;
        }
        if (it == Items.COAL_BLOCK) return 1.00f;
        if (it == Items.LAVA_BUCKET && kind == HEAT_FURNACE) return 1.00f;
        if (it == Items.BLAZE_ROD) return 0.75f;
        if (it == Items.DRIED_KELP_BLOCK) return kind == HEAT_CAMPFIRE ? 0.60f : 0.45f;
        if (it == Items.COAL || it == Items.CHARCOAL) return kind == HEAT_CAMPFIRE ? 0.45f : 0.38f;
        if (it == Items.BLAZE_POWDER) return 0.32f;
        String path = BuiltInRegistries.ITEM.getKey(it).getPath();
        if (path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_stem") || path.endsWith("_hyphae")) {
            return kind == HEAT_CAMPFIRE ? 0.25f : 0.20f;
        }
        if (path.endsWith("_planks") || path.equals("stick")) return 0.10f;
        return 0f;
    }

    /** Per-tick active heat-core depletion rate (magma lasts longest, open netherrack fire burns fastest). */
    public static float heatDrainPerTick(byte kind) {
        return switch (kind) {
            case HEAT_MAGMA -> 1.0f / 7200f;    // ~6 full cycles per lava bucket
            case HEAT_LAVA -> 1.0f / 6600f;     // ~5.5 cycles before cooling to magma
            case HEAT_FURNACE -> 1.0f / 5400f;  // ~4.5 cycles
            case HEAT_CAMPFIRE -> 1.0f / 4800f; // ~4 cycles
            case HEAT_FIRE -> 1.0f / 3200f;     // ~2.6 cycles (fast burn, high smoke)
            default -> 0f;
        };
    }

    /** Cooking speed multiplier per heat source (magma is best, campfire is safest/slowest). */
    public static float heatSpeedMult(byte kind) {
        return switch (kind) {
            case HEAT_MAGMA -> 1.28f;
            case HEAT_LAVA -> 1.20f;
            case HEAT_FIRE -> 1.12f;
            case HEAT_FURNACE -> 1.05f;
            case HEAT_CAMPFIRE -> 0.95f;
            default -> 1.0f;
        };
    }

    /** Purity/quality shift per heat source (magma yields cleanest product, open fire adds soot). */
    public static float heatPurityDelta(byte kind) {
        return switch (kind) {
            case HEAT_MAGMA -> 0.12f;
            case HEAT_FURNACE -> 0.06f;
            case HEAT_CAMPFIRE -> 0.04f;
            case HEAT_LAVA -> 0.04f;
            case HEAT_FIRE -> -0.05f;
            default -> 0f;
        };
    }

    /** Pressure spike multiplier per heat source (open fire spikes pressure, campfire/magma stay smooth). */
    public static float heatPressureMult(byte kind) {
        return switch (kind) {
            case HEAT_FIRE -> 1.18f;
            case HEAT_LAVA -> 1.06f;
            case HEAT_FURNACE -> 0.96f;
            case HEAT_MAGMA -> 0.90f;
            case HEAT_CAMPFIRE -> 0.85f;
            default -> 1.0f;
        };
    }

    public static String heatRefuelHint(byte kind) {
        return switch (kind) {
            case HEAT_MAGMA, HEAT_LAVA -> "Заправляй магму ведром лавы (+100%) или сгустком магмы (+35%)";
            case HEAT_CAMPFIRE -> "Подкидывай уголь, дрова или суш. ламинарию в костёр";
            case HEAT_FIRE -> "Подкидывай уголь, порошок ифрита или дерево в огонь";
            case HEAT_FURNACE -> "Заправляй печь углём, лавой или стержнем ифрита";
            default -> "Поставь источник жара под котёл";
        };
    }

    public static boolean isRuinedId(String id) {
        return id == null || id.isEmpty() || RAW_ID.equals(id) || ZHUZEVO_ID.equals(id);
    }

    public static String displayName(String id) {
        if (id == null || id.isEmpty() || RAW_ID.equals(id)) return "Жужево";
        return switch (id) {
            case "feta" -> "Фета";
            case "kola" -> "Кола";
            case "girion" -> "Гирион";
            case "sos" -> "СОС";
            case "sbp" -> "СБП";
            case "drun" -> "Друн";
            case "chups" -> "Чупс";
            case "borshevik" -> "Борщевик";
            case "ashveil" -> "Пепельная вуаль";
            case "soulfire" -> "Огонь душ";
            case "voidtear" -> "Слеза пустоты";
            case "zhuzevo" -> "Жужево";
            default -> "Неизвестный дистиллят";
        };
    }

    /** Saturated liquid/steam tint (0xRRGGBB) matching each substance visually. */
    public static int tint(String id) {
        if (id == null || id.isEmpty() || RAW_ID.equals(id)) return 0x6AA86D;
        return switch (id) {
            case "feta" -> 0xD9F0FF;
            case "kola" -> 0x4E3224;
            case "girion" -> 0x9C5BD6;
            case "sos" -> 0xF5B642;
            case "sbp" -> 0x45D9C4;
            case "drun" -> 0xB8FF52;
            case "chups" -> 0xFF66A8;
            case "borshevik" -> 0x57B84F;
            case "ashveil" -> 0x9AA0AD;
            case "soulfire" -> 0x3FD7FF;
            case "voidtear" -> 0x7A3CFF;
            case "zhuzevo" -> 0x6E5824;
            default -> 0x75B87B;
        };
    }

    /** Subtle steam veil color blended toward warm white vapor. */
    public static int steamTint(int mixRgb) {
        int r = ((mixRgb >> 16) & 255);
        int g = ((mixRgb >> 8) & 255);
        int b = (mixRgb & 255);
        int sr = (r * 45 + 228 * 55) / 100;
        int sg = (g * 45 + 226 * 55) / 100;
        int sb = (b * 45 + 218 * 55) / 100;
        return (sr << 16) | (sg << 8) | sb;
    }

    public static int blendTint(int a, int b, float t) {
        t = Math.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }

    public static int ingredientTint(ItemStack stack) {
        String key = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        int h = key.hashCode();
        if (key.contains("nether_wart") || key.contains("redstone") || key.contains("spider")) return 0xD14343;
        if (key.contains("glowstone") || key.contains("blaze") || key.contains("honey")) return 0xFFB83D;
        if (key.contains("sugar") || key.contains("quartz") || key.contains("bone")) return 0xEDF4FA;
        if (key.contains("slime") || key.contains("kelp") || key.contains("fern") || key.contains("moss") || key.contains("leaf") || key.contains("leaves") || key.contains("bamboo")) return 0x4FC45A;
        if (key.contains("soul") || key.contains("warped") || key.contains("prismarine") || key.contains("lapis")) return 0x3FD2EE;
        if (key.contains("amethyst") || key.contains("chorus") || key.contains("ender")) return 0xA85CEB;
        if (key.contains("gunpowder") || key.contains("coal") || key.contains("ash") || key.contains("wither")) return 0x525761;
        if (key.contains("crimson") || key.contains("poppy") || key.contains("sweet_berr")) return 0xE64C78;
        int r = 100 + Math.abs((h >> 16) % 130);
        int g = 100 + Math.abs((h >> 8) % 130);
        int b = 100 + Math.abs(h % 130);
        return (r << 16) | (g << 8) | b;
    }

    /** Returns fuel ticks added when stoking a burner/vat, or 0 if item is not fuel. */
    public static int fuelTicks(ItemStack stack) {
        Item it = stack.getItem();
        if (it == Items.BLAZE_ROD) return 2200;
        if (it == Items.BLAZE_POWDER) return 900;
        if (it == Items.COAL_BLOCK) return 3600;
        if (it == Items.LAVA_BUCKET) return 4200;
        if (it == Items.COAL || it == Items.CHARCOAL) return 1100;
        if (it == Items.DRIED_KELP_BLOCK) return 1800;
        if (it == Items.MAGMA_CREAM) return 1300;
        String path = BuiltInRegistries.ITEM.getKey(it).getPath();
        if (path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_stem") || path.endsWith("_hyphae")) return 600;
        if (path.endsWith("_planks") || path.equals("stick")) return 280;
        return 0;
    }

    public static float fuelHeatBoost(ItemStack stack) {
        Item it = stack.getItem();
        if (it == Items.BLAZE_ROD || it == Items.BLAZE_POWDER) return 0.26f;
        if (it == Items.LAVA_BUCKET || it == Items.MAGMA_CREAM) return 0.30f;
        if (it == Items.COAL_BLOCK) return 0.20f;
        if (it == Items.COAL || it == Items.CHARCOAL) return 0.14f;
        return 0.08f;
    }

    public static boolean isStirTool(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item it = stack.getItem();
        return it == Items.STICK || it == Items.WOODEN_SHOVEL || it == Items.STONE_SHOVEL
            || it == Items.IRON_SHOVEL || it == Items.COPPER_SHOVEL || it == Items.BLAZE_ROD
            || it == Items.BAMBOO || it == Items.BREEZE_ROD;
    }

    public static boolean isScrapeTool(ItemStack stack) {
        if (stack.isEmpty()) return true;
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return path.endsWith("_shovel") || path.endsWith("_sword") || path.endsWith("_hoe")
            || path.equals("shears") || path.equals("flint") || path.equals("stick") || path.equals("brush");
    }

    public static boolean isSmokeHerb(ItemStack stack) {
        if (stack.isEmpty()) return false;
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        return path.contains("leaves") || path.equals("fern") || path.equals("large_fern")
            || path.equals("kelp") || path.equals("dried_kelp") || path.equals("vine")
            || path.equals("seagrass") || path.equals("crimson_roots") || path.equals("warped_roots")
            || path.equals("nether_sprouts") || path.equals("nether_wart") || path.equals("sweet_berries")
            || path.equals("glow_berries") || path.equals("brown_mushroom") || path.equals("red_mushroom")
            || path.equals("sugar_cane") || path.equals("moss_carpet");
    }

    public static boolean isWashItem(ItemStack stack) {
        Item it = stack.getItem();
        return it == Items.WET_SPONGE || it == Items.WATER_BUCKET || it == Items.SPONGE;
    }

    public static boolean isMaskItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item it = stack.getItem();
        if (it == Items.WET_SPONGE || it == Items.SPONGE || it == Items.PAPER
            || it == Items.MOSS_CARPET || it == Items.CARVED_PUMPKIN) return true;
        return BuiltInRegistries.ITEM.getKey(it).getPath().endsWith("_wool");
    }

    public static boolean isWrenchOrValveItem(ItemStack stack) {
        if (stack.isEmpty()) return true;
        Item it = stack.getItem();
        return it == Items.IRON_INGOT || it == Items.COPPER_INGOT || it == Items.STICK
            || it == Items.LEVER || it == Items.TRIPWIRE_HOOK;
    }

    /** Items that explicitly commission a vanilla multiblock structure into a live brewing factory. */
    public static boolean isCommissionTool(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Item it = stack.getItem();
        return it == Items.IRON_INGOT || it == Items.COPPER_INGOT || it == Items.FLINT_AND_STEEL;
    }

    public static String agingRoman(int tier) {
        return switch (Math.clamp(tier, 0, 3)) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> "";
        };
    }

    public static String productSuffix(byte outputKind) {
        return switch (outputKind) {
            case BrewGraph.OUT_BARREL -> "настойка";
            case BrewGraph.OUT_POWDER -> "порошок";
            case BrewGraph.OUT_RACK -> "смесь";
            case BrewGraph.OUT_PRESS -> "таблетка";
            default -> "сырьё";
        };
    }
}
