import java.util.ArrayList;
import java.util.List;

/** Running statistics over everything received so far. All access is synchronized. */
final class Stats {

    static final int BITMAP_SIZE = 384;
    private static final int RING_BYTES = BITMAP_SIZE * BITMAP_SIZE / 8;
    private static final int MAX_HISTORY = 600;
    static final int LONGEST_BIN = 20;

    /** One point of the running chart: how far each statistic is from its expected value. */
    static final class Point {
        final long bytes;
        final double balanceZ;
        final double chiZ;
        final double serialZ;

        Point(long bytes, double balanceZ, double chiZ, double serialZ) {
            this.bytes = bytes;
            this.balanceZ = balanceZ;
            this.chiZ = chiZ;
            this.serialZ = serialZ;
        }
    }

    static final class Snapshot {
        long bytes;
        long[] histogram;
        int[] pairs;
        byte[] recent;
        double onesFraction;
        double mean;
        double entropy;
        double chiSquare;
        double chiP;
        double serialCorrelation;
        double balanceZ;
        double chiZ;
        double serialZ;
        List<Point> history;
        long[][] runs;
        double[] spectrum;
        double[] correlations;
        long bitPairs;
        long[] walk;
        long walkStep;
        long spectrumBlocks;
        int[] longestRun;
    }

    private final long[] histogram = new long[256];
    private final long[][] runs = new long[2][LONGEST_BIN];
    private final int[] longestRun = new int[2];
    private int runBit = -1;
    private int runLength;
    private final SpectrumAverage spectrum = new SpectrumAverage();
    private final BitTrends trends = new BitTrends();
    private final int[] pairs = new int[65536];
    private final byte[] ring = new byte[RING_BYTES];
    private final List<Point> history = new ArrayList<>();
    private long bytes;
    private long ones;
    private long sum;
    private long sumSquares;
    private long sumProducts;
    private int first = -1;
    private int previous = -1;
    private long historyStep = 1024;
    private long nextPoint = 1024;

    synchronized void add(byte[] data, int length) {
        for (int i = 0; i < length; i++) {
            int value = data[i] & 0xff;
            histogram[value]++;
            addBits(value);
            spectrum.add(value);
            trends.add(value);
            ones += Integer.bitCount(value);
            sum += value;
            sumSquares += value * value;
            if (previous >= 0) {
                sumProducts += previous * value;
                if (pairs[(previous << 8) | value] < Integer.MAX_VALUE) {
                    pairs[(previous << 8) | value]++;
                }
            } else {
                first = value;
            }
            previous = value;
            ring[(int) (bytes % RING_BYTES)] = data[i];
            bytes++;
            if (bytes >= nextPoint) {
                addPoint();
            }
        }
    }

    /** Counts each run of equal bits when the other bit value ends it. */
    private void addBits(int value) {
        for (int shift = 7; shift >= 0; shift--) {
            int bit = value >> shift & 1;
            if (bit == runBit) {
                runLength++;
            } else {
                if (runBit >= 0) {
                    runs[runBit][Math.min(runLength, LONGEST_BIN) - 1]++;
                }
                runBit = bit;
                runLength = 1;
            }
            longestRun[bit] = Math.max(longestRun[bit], runLength);
        }
    }

    private void addPoint() {
        history.add(new Point(bytes, balanceZ(), chiZ(chiSquare()), serialZ()));
        if (history.size() >= MAX_HISTORY) {
            for (int i = history.size() - 2; i >= 0; i -= 2) {
                history.remove(i);
            }
            historyStep *= 2;
        }
        nextPoint = bytes + historyStep;
    }

    private double balanceZ() {
        double bits = 8.0 * bytes;
        return bytes == 0 ? 0 : (2.0 * ones - bits) / Math.sqrt(bits);
    }

    private double chiSquare() {
        if (bytes == 0) {
            return 0;
        }
        double expected = bytes / 256.0;
        double chi = 0;
        for (long count : histogram) {
            double difference = count - expected;
            chi += difference * difference / expected;
        }
        return chi;
    }

    /** Wilson-Hilferty approximation of the chi-square distribution with 255 degrees of freedom. */
    private static double chiZ(double chi) {
        double k = 255;
        double v = 2 / (9 * k);
        return (Math.cbrt(chi / k) - (1 - v)) / Math.sqrt(v);
    }

    /** Circular lag-1 correlation of byte values. */
    private double serialCorrelation() {
        if (bytes < 2) {
            return 0;
        }
        double n = bytes;
        double products = sumProducts + (double) previous * first;
        double denominator = n * sumSquares - (double) sum * sum;
        return denominator == 0 ? 1 : (n * products - (double) sum * sum) / denominator;
    }

    private double serialZ() {
        return serialCorrelation() * Math.sqrt(bytes);
    }

    synchronized Snapshot snapshot() {
        Snapshot s = new Snapshot();
        s.bytes = bytes;
        s.histogram = histogram.clone();
        s.pairs = pairs.clone();
        int kept = (int) Math.min(bytes, RING_BYTES);
        s.recent = new byte[kept];
        long start = bytes - kept;
        for (int i = 0; i < kept; i++) {
            s.recent[i] = ring[(int) ((start + i) % RING_BYTES)];
        }
        if (bytes > 0) {
            s.onesFraction = ones / (8.0 * bytes);
            s.mean = (double) sum / bytes;
            for (long count : histogram) {
                if (count > 0) {
                    double p = (double) count / bytes;
                    s.entropy -= p * Math.log(p) / Math.log(2);
                }
            }
            s.chiSquare = chiSquare();
            s.chiZ = chiZ(s.chiSquare);
            s.chiP = 0.5 * erfc(s.chiZ / Math.sqrt(2));
            s.serialCorrelation = serialCorrelation();
            s.balanceZ = balanceZ();
            s.serialZ = serialZ();
        }
        s.history = new ArrayList<>(history);
        s.runs = new long[][] {runs[0].clone(), runs[1].clone()};
        s.longestRun = longestRun.clone();
        s.spectrum = spectrum.average();
        s.spectrumBlocks = spectrum.blocks();
        s.correlations = trends.correlations();
        s.bitPairs = trends.pairs();
        s.walk = trends.walk();
        s.walkStep = trends.step();
        return s;
    }

    private static double erfc(double x) {
        double z = Math.abs(x);
        double t = 1 / (1 + 0.5 * z);
        double r = t * Math.exp(-z * z - 1.26551223 + t * (1.00002368 + t * (0.37409196 + t * (0.09678418
                + t * (-0.18628806 + t * (0.27886807 + t * (-1.13520398 + t * (1.48851587
                + t * (-0.82215223 + t * 0.17087277)))))))));
        return x >= 0 ? r : 2 - r;
    }
}
