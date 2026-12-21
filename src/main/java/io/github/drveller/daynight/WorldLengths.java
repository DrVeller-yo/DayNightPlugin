package io.github.drveller.daynight;

/**
 * Day and night lengths in seconds for one world.
 */
public record WorldLengths(int daySeconds, int nightSeconds) {

    public static final int MIN_SECONDS = 1;
    public static final int MAX_SECONDS = 86_400;
    public static final int VANILLA_SECONDS = 600;

    private static final double VANILLA_PHASE_TICKS = 12_000.0;
    private static final double TICKS_PER_SECOND = 20.0;

    public WorldLengths {
        if (daySeconds < MIN_SECONDS || daySeconds > MAX_SECONDS) {
            throw new IllegalArgumentException("Invalid day length: " + daySeconds);
        }
        if (nightSeconds < MIN_SECONDS || nightSeconds > MAX_SECONDS) {
            throw new IllegalArgumentException("Invalid night length: " + nightSeconds);
        }
    }

    /**
     * Converts a phase length into world clock ticks per game tick.
     * Vanilla gives 12000 ticks to a phase, so 600 seconds gives a rate of 1.0.
     */
    public static float rateForSeconds(int seconds) {
        return (float) (VANILLA_PHASE_TICKS / (seconds * TICKS_PER_SECOND));
    }

    public float rateFor(boolean daytime) {
        return rateForSeconds(daytime ? this.daySeconds : this.nightSeconds);
    }
}
