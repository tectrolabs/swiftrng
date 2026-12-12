import java.util.Arrays;

/** Running bit-level autocorrelation and random walk. */
final class BitTrends {

    static final int LAGS = 128;
    private static final int MAX_POINTS = 1600;

    private final long[] mismatches = new long[LAGS];
    private long word;
    private long previous;
    private long beforePrevious;
    private int filled;
    private long words;
    private long pairs;

    private final long[] walk = new long[MAX_POINTS];
    private int points;
    private long step = 64;
    private long bytes;
    private long position;

    void add(int value) {
        bytes++;
        position += 2 * Integer.bitCount(value) - 8;
        if (bytes % step == 0) {
            walk[points++] = position;
            if (points == MAX_POINTS) {
                for (int i = 0; i < MAX_POINTS / 2; i++) {
                    walk[i] = walk[2 * i + 1];
                }
                points = MAX_POINTS / 2;
                step *= 2;
            }
        }
        word = word << 8 | value;
        if (++filled == 8) {
            correlate();
            filled = 0;
        }
    }

    /** Compares 64 bits at once with the bits 1 to 128 places earlier; the earliest bit is the highest. */
    private void correlate() {
        if (words >= 2) {
            for (int lag = 1; lag < 64; lag++) {
                mismatches[lag - 1] += Long.bitCount(word ^ (word >>> lag | previous << 64 - lag));
                mismatches[lag + 63] += Long.bitCount(word ^ (previous >>> lag | beforePrevious << 64 - lag));
            }
            mismatches[63] += Long.bitCount(word ^ previous);
            mismatches[127] += Long.bitCount(word ^ beforePrevious);
            pairs += 64;
        }
        beforePrevious = previous;
        previous = word;
        words++;
    }

    long pairs() {
        return pairs;
    }

    /** Correlation of the bits, as +1 and -1, with those 1 to 128 places earlier. */
    double[] correlations() {
        double[] result = new double[LAGS];
        for (int i = 0; pairs > 0 && i < LAGS; i++) {
            result[i] = 1 - 2.0 * mismatches[i] / pairs;
        }
        return result;
    }

    /** Position after every "step" bytes, followed by the current position. */
    long[] walk() {
        long[] result = Arrays.copyOf(walk, points + 1);
        result[points] = position;
        return result;
    }

    long step() {
        return step;
    }
}
