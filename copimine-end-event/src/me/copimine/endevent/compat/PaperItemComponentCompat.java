package me.copimine.endevent.compat;

import java.lang.reflect.Method;
import org.bukkit.inventory.ItemStack;

/**
 * Runtime bridge for Paper's typed data-component API.
 *
 * <p>Paper 26.3 exposes {@code io.papermc.paper.datacomponent.*} and the typed
 * {@code ItemStack#hasData}/{@code ItemStack#setData} methods, but the legacy
 * Paper 1.21.1 API that the CI compatibility gate compiles against does not
 * contain them at all. A direct reference therefore fails the legacy compile
 * while doing nothing useful at runtime on the modern server.</p>
 *
 * <p>This adapter resolves the component API reflectively. On 26.3 it sets a
 * real {@code CONSUMABLE} component so the carrier charge is a legitimately
 * usable item; on the legacy API it degrades to a no-op instead of failing to
 * load. The class only ever reads public Paper API and never caches anything
 * across a server reload.</p>
 */
public final class PaperItemComponentCompat {

    /** {@code DataComponentTypes.CONSUMABLE}, or {@code null} when unavailable. */
    private static final Object CONSUMABLE_TYPE;
    private static final Object ANIMATION_NONE;
    private static final Method HAS_DATA;
    private static final Method SET_DATA_VALUED;
    private static final Method CONSUMABLE_STATIC;
    private static final Method BUILDER_CONSUME_SECONDS;
    private static final Method BUILDER_ANIMATION;
    private static final Method BUILDER_HAS_PARTICLES;
    private static final Method BUILDER_BUILD;

    static {
        Object consumableType = null;
        Object animationNone = null;
        Method hasData = null;
        Method setData = null;
        Method consumableStatic = null;
        Method consumeSeconds = null;
        Method animation = null;
        Method hasParticles = null;
        Method build = null;
        try {
            Class<?> componentType = Class.forName(
                    "io.papermc.paper.datacomponent.DataComponentType");
            Class<?> valued = Class.forName(
                    "io.papermc.paper.datacomponent.DataComponentType$Valued");
            Class<?> types = Class.forName("io.papermc.paper.datacomponent.DataComponentTypes");
            consumableType = types.getField("CONSUMABLE").get(null);
            Class<?> consumable = Class.forName(
                    "io.papermc.paper.datacomponent.item.Consumable");
            Class<?> builder = Class.forName(
                    "io.papermc.paper.datacomponent.item.Consumable$Builder");
            Class<?> useAnimation = Class.forName(
                    "io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation");
            animationNone = useAnimation.getField("NONE").get(null);

            hasData = ItemStack.class.getMethod("hasData", componentType);
            setData = ItemStack.class.getMethod("setData", valued, Object.class);
            consumableStatic = consumable.getMethod("consumable");
            consumeSeconds = builder.getMethod("consumeSeconds", float.class);
            animation = builder.getMethod("animation", useAnimation);
            hasParticles = builder.getMethod("hasConsumeParticles", boolean.class);
            build = builder.getMethod("build");
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            // Legacy API: no component support. Every entry point stays a no-op.
            consumableType = null;
            animationNone = null;
            hasData = null;
            setData = null;
            consumableStatic = null;
            consumeSeconds = null;
            animation = null;
            hasParticles = null;
            build = null;
        }
        CONSUMABLE_TYPE = consumableType;
        ANIMATION_NONE = animationNone;
        HAS_DATA = hasData;
        SET_DATA_VALUED = setData;
        CONSUMABLE_STATIC = consumableStatic;
        BUILDER_CONSUME_SECONDS = consumeSeconds;
        BUILDER_ANIMATION = animation;
        BUILDER_HAS_PARTICLES = hasParticles;
        BUILDER_BUILD = build;
    }

    private PaperItemComponentCompat() {
    }

    /** Whether the typed component API resolved on this server. */
    public static boolean isAvailable() {
        return CONSUMABLE_TYPE != null && HAS_DATA != null && SET_DATA_VALUED != null
                && CONSUMABLE_STATIC != null && BUILDER_CONSUME_SECONDS != null
                && BUILDER_ANIMATION != null && BUILDER_HAS_PARTICLES != null
                && BUILDER_BUILD != null;
    }

    /** @return true only when the stack really carries a CONSUMABLE component. */
    public static boolean hasConsumable(ItemStack stack) {
        if (stack == null || !isAvailable()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(HAS_DATA.invoke(stack, CONSUMABLE_TYPE));
        } catch (ReflectiveOperationException | RuntimeException unreadable) {
            return false;
        }
    }

    /**
     * Set a silent CONSUMABLE component with the requested use duration.
     *
     * @return true when the component was actually applied.
     */
    public static boolean configureConsumable(ItemStack stack, float consumeSecondsValue) {
        if (stack == null || !isAvailable() || !Float.isFinite(consumeSecondsValue)
                || consumeSecondsValue <= 0.0F) {
            return false;
        }
        try {
            Object builder = CONSUMABLE_STATIC.invoke(null);
            builder = BUILDER_CONSUME_SECONDS.invoke(builder, consumeSecondsValue);
            builder = BUILDER_ANIMATION.invoke(builder, ANIMATION_NONE);
            builder = BUILDER_HAS_PARTICLES.invoke(builder, false);
            Object consumable = BUILDER_BUILD.invoke(builder);
            SET_DATA_VALUED.invoke(stack, CONSUMABLE_TYPE, consumable);
            return true;
        } catch (ReflectiveOperationException | RuntimeException unwritable) {
            return false;
        }
    }
}
