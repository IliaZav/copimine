package me.copimine.endevent.domain;

/**
 * The only health-phase vocabulary used by the current End Rift boss.
 *
 * <p>Exactly four phases, per master spec chapter 9.1: the thresholds are
 * 70/50/30% of maximum health. HUNT and RAGE were removed by the approved
 * design; the old six-phase ladder is gone and must not be restored.</p>
 *
 * <table>
 *   <caption>Approved phases</caption>
 *   <tr><th>Range</th><th>Phase</th></tr>
 *   <tr><td>100–70%</td><td>{@link #AWAKENING}</td></tr>
 *   <tr><td>70–50%</td><td>{@link #RIFT}</td></tr>
 *   <tr><td>50–30%</td><td>{@link #OVERLOAD}</td></tr>
 *   <tr><td>30–0%</td><td>{@link #LAST_SEAL}</td></tr>
 * </table>
 */
public enum BossPhase {
    AWAKENING(1.00D, 0.70D, "Хранитель Разлома — Пробуждение", "PURPLE"),
    RIFT(0.70D, 0.50D, "Хранитель Разлома — Разлом", "PINK"),
    OVERLOAD(0.50D, 0.30D, "Хранитель Разлома — Перегрузка", "YELLOW"),
    LAST_SEAL(0.30D, 0.00D, "Хранитель Разлома — Последняя Печать", "WHITE");

    private final double upperExclusive;
    private final double lowerInclusive;
    private final String title;
    private final String color;

    BossPhase(double upperExclusive, double lowerInclusive, String title, String color) {
        this.upperExclusive = upperExclusive;
        this.lowerInclusive = lowerInclusive;
        this.title = title;
        this.color = color;
    }

    public double upperExclusive() {
        return upperExclusive;
    }

    public double lowerInclusive() {
        return lowerInclusive;
    }

    public String title() {
        return title;
    }

    /** Stable title accessor for the server boss-bar adapter. */
    public String bossBarTitle() {
        return title;
    }

    public String color() {
        return color;
    }

    public int rank() {
        return ordinal();
    }

    public static BossPhase forHealth(double health, double maxHealth) {
        double safeMax = finite(maxHealth) && maxHealth > 0.0D ? maxHealth : 1.0D;
        double fraction = Math.max(0.0D, Math.min(1.0D,
                (finite(health) ? health : 0.0D) / safeMax));
        for (BossPhase stage : values()) {
            if (fraction > stage.lowerInclusive && fraction <= stage.upperExclusive
                    || stage == LAST_SEAL && fraction <= stage.upperExclusive) {
                return stage;
            }
        }
        return AWAKENING;
    }

    private static boolean finite(double value) {
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }
}
