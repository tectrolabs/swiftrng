import java.util.ArrayList;
import java.util.List;

/**
 * The fifteen statistical tests of NIST SP 800-22 Rev. 1a, applied to one sequence of bits held as
 * an array of 0 and 1. Test parameters are those of the NIST reference software.
 */
final class Sp80022 {

    static final int SEQUENCE_BITS = 1_000_000;
    static final double ALPHA = 0.01;

    static final String[] NAMES = {"Frequency (monobit)", "Block frequency", "Runs", "Longest run of ones",
            "Binary matrix rank", "Discrete Fourier transform", "Non-overlapping template", "Overlapping template",
            "Maurer's universal", "Linear complexity", "Serial", "Approximate entropy", "Cumulative sums",
            "Random excursions", "Random excursions variant"};

    private Sp80022() {
    }

    /** P-values of each test in the order of NAMES; an empty array means the test does not apply. */
    static List<double[]> run(byte[] bits) {
        List<double[]> results = new ArrayList<>();
        results.add(new double[] {frequency(bits)});
        results.add(new double[] {blockFrequency(bits, 128)});
        results.add(new double[] {runs(bits)});
        results.add(new double[] {longestRun(bits)});
        results.add(new double[] {rank(bits)});
        results.add(new double[] {fourier(bits)});
        results.add(nonOverlapping(bits, 9));
        results.add(new double[] {overlapping(bits)});
        results.add(new double[] {universal(bits)});
        results.add(new double[] {linearComplexity(bits, 500)});
        results.add(serial(bits, 16));
        results.add(new double[] {approximateEntropy(bits, 10)});
        results.add(new double[] {cumulativeSums(bits, false), cumulativeSums(bits, true)});
        results.add(excursions(bits));
        results.add(excursionsVariant(bits));
        return results;
    }

    static double frequency(byte[] bits) {
        long sum = 0;
        for (byte bit : bits) {
            sum += 2 * bit - 1;
        }
        return erfc(Math.abs(sum) / Math.sqrt(bits.length) / Math.sqrt(2));
    }

    static double blockFrequency(byte[] bits, int size) {
        int blocks = bits.length / size;
        double sum = 0;
        for (int block = 0; block < blocks; block++) {
            int ones = 0;
            for (int i = 0; i < size; i++) {
                ones += bits[block * size + i];
            }
            double difference = (double) ones / size - 0.5;
            sum += difference * difference;
        }
        return igamc(blocks / 2.0, 4.0 * size * sum / 2);
    }

    static double runs(byte[] bits) {
        int n = bits.length;
        int ones = 0;
        int runs = 1;
        for (int i = 0; i < n; i++) {
            ones += bits[i];
            if (i > 0 && bits[i] != bits[i - 1]) {
                runs++;
            }
        }
        double pi = (double) ones / n;
        if (Math.abs(pi - 0.5) >= 2 / Math.sqrt(n)) {
            return 0;
        }
        return erfc(Math.abs(runs - 2.0 * n * pi * (1 - pi)) / (2 * Math.sqrt(2.0 * n) * pi * (1 - pi)));
    }

    /** Uses blocks of 10,000 bits, the choice for sequences of 750,000 bits or more. */
    static double longestRun(byte[] bits) {
        int size = 10000;
        double[] pi = {0.0882, 0.2092, 0.2483, 0.1933, 0.1208, 0.0675, 0.0727};
        int blocks = bits.length / size;
        int[] counts = new int[pi.length];
        for (int block = 0; block < blocks; block++) {
            int longest = 0;
            int run = 0;
            for (int i = 0; i < size; i++) {
                run = bits[block * size + i] == 1 ? run + 1 : 0;
                longest = Math.max(longest, run);
            }
            counts[Math.max(0, Math.min(6, longest - 10))]++;
        }
        return igamc(3, chiSquare(counts, pi, blocks) / 2);
    }

    static double rank(byte[] bits) {
        int size = 32;
        int matrices = bits.length / (size * size);
        double full = rankProbability(32);
        double oneLess = rankProbability(31);
        int[] counts = new int[3];
        long[] rows = new long[size];
        for (int m = 0; m < matrices; m++) {
            for (int r = 0; r < size; r++) {
                long row = 0;
                for (int c = 0; c < size; c++) {
                    row = row << 1 | bits[(m * size + r) * size + c];
                }
                rows[r] = row;
            }
            int rank = binaryRank(rows);
            counts[rank == 32 ? 0 : rank == 31 ? 1 : 2]++;
        }
        double[] pi = {full, oneLess, 1 - full - oneLess};
        return Math.exp(-chiSquare(counts, pi, matrices) / 2);
    }

    private static double rankProbability(int rank) {
        double product = 1;
        for (int i = 0; i < rank; i++) {
            product *= (1 - Math.pow(2, i - 32)) * (1 - Math.pow(2, i - 32)) / (1 - Math.pow(2, i - rank));
        }
        return Math.pow(2, rank * (64 - rank) - 1024) * product;
    }

    private static int binaryRank(long[] rows) {
        int rank = 0;
        for (int column = 31; column >= 0; column--) {
            long mask = 1L << column;
            int pivot = rank;
            while (pivot < rows.length && (rows[pivot] & mask) == 0) {
                pivot++;
            }
            if (pivot == rows.length) {
                continue;
            }
            long swap = rows[pivot];
            rows[pivot] = rows[rank];
            rows[rank] = swap;
            for (int r = rank + 1; r < rows.length; r++) {
                if ((rows[r] & mask) != 0) {
                    rows[r] ^= swap;
                }
            }
            rank++;
        }
        return rank;
    }

    /** Transforms a sequence of any length with Bluestein's algorithm. */
    static double fourier(byte[] bits) {
        int n = bits.length;
        int size = Integer.highestOneBit(2 * n - 1) << 1;
        double[] cos = new double[n];
        double[] sin = new double[n];
        double[] aRe = new double[size];
        double[] aIm = new double[size];
        double[] bRe = new double[size];
        double[] bIm = new double[size];
        for (int k = 0; k < n; k++) {
            double angle = Math.PI * ((long) k * k % (2L * n)) / n;
            cos[k] = Math.cos(angle);
            sin[k] = Math.sin(angle);
            double x = 2 * bits[k] - 1;
            aRe[k] = x * cos[k];
            aIm[k] = -x * sin[k];
            bRe[k] = cos[k];
            bIm[k] = sin[k];
            if (k > 0) {
                bRe[size - k] = cos[k];
                bIm[size - k] = sin[k];
            }
        }
        SpectrumAverage.transform(aRe, aIm);
        SpectrumAverage.transform(bRe, bIm);
        for (int i = 0; i < size; i++) {
            double re = aRe[i] * bRe[i] - aIm[i] * bIm[i];
            double im = aRe[i] * bIm[i] + aIm[i] * bRe[i];
            aRe[i] = re;
            aIm[i] = -im;
        }
        SpectrumAverage.transform(aRe, aIm);
        double threshold = Math.sqrt(Math.log(1 / 0.05) * n);
        int below = 0;
        for (int k = 0; k < n / 2; k++) {
            if (Math.hypot(aRe[k], aIm[k]) / size < threshold) {
                below++;
            }
        }
        double d = (below - 0.95 * n / 2) / Math.sqrt(n * 0.95 * 0.05 / 4);
        return erfc(Math.abs(d) / Math.sqrt(2));
    }

    /** One p-value for every template of m bits that cannot overlap itself (148 of them for m = 9). */
    static double[] nonOverlapping(byte[] bits, int m) {
        int[] index = new int[1 << m];
        List<Integer> templates = new ArrayList<>();
        for (int value = 0; value < 1 << m; value++) {
            boolean periodic = false;
            for (int shift = 1; shift < m; shift++) {
                periodic |= value >>> shift == (value & (1 << m - shift) - 1);
            }
            index[value] = periodic ? -1 : templates.size();
            if (!periodic) {
                templates.add(value);
            }
        }
        int blocks = 8;
        int size = bits.length / blocks;
        int count = templates.size();
        double mean = (size - m + 1) / Math.pow(2, m);
        double variance = size * (1 / Math.pow(2, m) - (2 * m - 1) / Math.pow(2, 2 * m));
        double[] chi = new double[count];
        for (int block = 0; block < blocks; block++) {
            int[] found = new int[count];
            int[] free = new int[count];
            int window = 0;
            for (int i = 0; i < size; i++) {
                window = (window << 1 | bits[block * size + i]) & (1 << m) - 1;
                int t = i >= m - 1 ? index[window] : -1;
                if (t >= 0 && i - m + 1 >= free[t]) {
                    found[t]++;
                    free[t] = i + 1;
                }
            }
            for (int t = 0; t < count; t++) {
                chi[t] += (found[t] - mean) * (found[t] - mean) / variance;
            }
        }
        double[] p = new double[count];
        for (int t = 0; t < count; t++) {
            p[t] = igamc(blocks / 2.0, chi[t] / 2);
        }
        return p;
    }

    static double overlapping(byte[] bits) {
        int m = 9;
        int size = 1032;
        double[] pi = {0.364091, 0.185659, 0.139381, 0.100571, 0.070432, 0.139865};
        int blocks = bits.length / size;
        int[] counts = new int[pi.length];
        for (int block = 0; block < blocks; block++) {
            int found = 0;
            int run = 0;
            for (int i = 0; i < size; i++) {
                run = bits[block * size + i] == 1 ? run + 1 : 0;
                if (run >= m) {
                    found++;
                }
            }
            counts[Math.min(found, 5)]++;
        }
        return igamc(2.5, chiSquare(counts, pi, blocks) / 2);
    }

    /** Uses 7-bit blocks and 1,280 of them for initialization, the choice for a million bits. */
    static double universal(byte[] bits) {
        int length = 7;
        int initial = 1280;
        int blocks = bits.length / length - initial;
        int[] last = new int[1 << length];
        double sum = 0;
        for (int i = 1; i <= initial + blocks; i++) {
            int value = 0;
            for (int j = 0; j < length; j++) {
                value = value << 1 | bits[(i - 1) * length + j];
            }
            if (i > initial) {
                sum += Math.log(i - last[value]) / Math.log(2);
            }
            last[value] = i;
        }
        double c = 0.7 - 0.8 / length + (4 + 32.0 / length) * Math.pow(blocks, -3.0 / length) / 15;
        double sigma = c * Math.sqrt(3.125 / blocks);
        return erfc(Math.abs(sum / blocks - 6.1962507) / (Math.sqrt(2) * sigma));
    }

    static double linearComplexity(byte[] bits, int size) {
        double[] pi = {0.010417, 0.03125, 0.125, 0.5, 0.25, 0.0625, 0.020833};
        int blocks = bits.length / size;
        int sign = size % 2 == 0 ? 1 : -1;
        double mean = size / 2.0 + (9 - sign) / 36.0 - (size / 3.0 + 2.0 / 9) / Math.pow(2, size);
        int[] counts = new int[pi.length];
        byte[] c = new byte[size];
        byte[] b = new byte[size];
        byte[] t = new byte[size];
        for (int block = 0; block < blocks; block++) {
            int at = block * size;
            java.util.Arrays.fill(c, (byte) 0);
            java.util.Arrays.fill(b, (byte) 0);
            c[0] = 1;
            b[0] = 1;
            int complexity = 0;
            int changed = -1;
            for (int n = 0; n < size; n++) {
                int discrepancy = bits[at + n];
                for (int i = 1; i <= complexity; i++) {
                    discrepancy ^= c[i] & bits[at + n - i];
                }
                if (discrepancy == 1) {
                    System.arraycopy(c, 0, t, 0, size);
                    int shift = n - changed;
                    for (int i = 0; i + shift < size; i++) {
                        c[i + shift] ^= b[i];
                    }
                    if (complexity <= n / 2) {
                        complexity = n + 1 - complexity;
                        changed = n;
                        System.arraycopy(t, 0, b, 0, size);
                    }
                }
            }
            double value = sign * (complexity - mean) + 2.0 / 9;
            int bin = value <= -2.5 ? 0 : value > 2.5 ? 6 : (int) Math.ceil(value + 2.5);
            counts[bin]++;
        }
        return igamc(3, chiSquare(counts, pi, blocks) / 2);
    }

    static double[] serial(byte[] bits, int m) {
        double first = psiSquare(bits, m);
        double second = psiSquare(bits, m - 1);
        double third = psiSquare(bits, m - 2);
        return new double[] {igamc(Math.pow(2, m - 2), (first - second) / 2),
                igamc(Math.pow(2, m - 3), (first - 2 * second + third) / 2)};
    }

    /** How often each pattern of m bits occurs, reading the sequence as a circle. */
    private static int[] patterns(byte[] bits, int m) {
        int n = bits.length;
        int[] counts = new int[1 << m];
        int window = 0;
        for (int i = 0; i < n + m - 1; i++) {
            window = (window << 1 | bits[i % n]) & (1 << m) - 1;
            if (i >= m - 1) {
                counts[window]++;
            }
        }
        return counts;
    }

    private static double psiSquare(byte[] bits, int m) {
        double sum = 0;
        for (int count : patterns(bits, m)) {
            sum += (double) count * count;
        }
        return sum * (1 << m) / bits.length - bits.length;
    }

    static double approximateEntropy(byte[] bits, int m) {
        double[] phi = new double[2];
        for (int k = 0; k < 2; k++) {
            for (int count : patterns(bits, m + k)) {
                if (count > 0) {
                    double share = (double) count / bits.length;
                    phi[k] += share * Math.log(share);
                }
            }
        }
        double chi = 2.0 * bits.length * (Math.log(2) - (phi[0] - phi[1]));
        return igamc(Math.pow(2, m - 1), chi / 2);
    }

    static double cumulativeSums(byte[] bits, boolean reverse) {
        int n = bits.length;
        int sum = 0;
        int z = 0;
        for (int i = 0; i < n; i++) {
            sum += 2 * bits[reverse ? n - 1 - i : i] - 1;
            z = Math.max(z, Math.abs(sum));
        }
        double root = Math.sqrt(n);
        double p = 1;
        for (int k = (-n / z + 1) / 4; k <= (n / z - 1) / 4; k++) {
            p -= normal((4 * k + 1) * z / root) - normal((4 * k - 1) * z / root);
        }
        for (int k = (-n / z - 3) / 4; k <= (n / z - 1) / 4; k++) {
            p += normal((4 * k + 3) * z / root) - normal((4 * k + 1) * z / root);
        }
        return p;
    }

    /** States -4 to -1 and 1 to 4; empty when the walk returns to zero fewer than 500 times. */
    static double[] excursions(byte[] bits) {
        int[][] counts = new int[9][6];
        int[] visits = new int[9];
        int cycles = 0;
        int sum = 0;
        for (int i = 0; i < bits.length; i++) {
            sum += 2 * bits[i] - 1;
            if (sum != 0 && Math.abs(sum) <= 4) {
                visits[sum + 4]++;
            }
            if (sum == 0 || i == bits.length - 1) {
                cycles++;
                for (int state = 0; state < 9; state++) {
                    counts[state][Math.min(visits[state], 5)]++;
                    visits[state] = 0;
                }
            }
        }
        if (cycles < 500) {
            return new double[0];
        }
        double[] p = new double[8];
        for (int k = 0; k < 8; k++) {
            int x = k < 4 ? k - 4 : k - 3;
            double miss = 1 - 1.0 / (2 * Math.abs(x));
            double[] pi = new double[6];
            pi[0] = miss;
            for (int visit = 1; visit < 5; visit++) {
                pi[visit] = Math.pow(miss, visit - 1) / (4.0 * x * x);
            }
            pi[5] = Math.pow(miss, 4) / (2 * Math.abs(x));
            p[k] = igamc(2.5, chiSquare(counts[x + 4], pi, cycles) / 2);
        }
        return p;
    }

    /** States -9 to -1 and 1 to 9; empty under the same condition as the excursions test. */
    static double[] excursionsVariant(byte[] bits) {
        int[] visits = new int[19];
        int cycles = 0;
        int sum = 0;
        for (int i = 0; i < bits.length; i++) {
            sum += 2 * bits[i] - 1;
            if (Math.abs(sum) <= 9) {
                visits[sum + 9]++;
            }
            if (sum == 0 || i == bits.length - 1) {
                cycles++;
            }
        }
        if (cycles < 500) {
            return new double[0];
        }
        double[] p = new double[18];
        for (int k = 0; k < 18; k++) {
            int x = k < 9 ? k - 9 : k - 8;
            p[k] = erfc(Math.abs(visits[x + 9] - cycles) / Math.sqrt(2.0 * cycles * (4 * Math.abs(x) - 2)));
        }
        return p;
    }

    private static double chiSquare(int[] counts, double[] probability, int total) {
        double chi = 0;
        for (int i = 0; i < probability.length; i++) {
            double expected = total * probability[i];
            chi += (counts[i] - expected) * (counts[i] - expected) / expected;
        }
        return chi;
    }

    static double erfc(double x) {
        double tail = x == 0 ? 1 : igamc(0.5, x * x);
        return x >= 0 ? tail : 2 - tail;
    }

    private static double normal(double z) {
        return 0.5 * erfc(-z / Math.sqrt(2));
    }

    /** Upper regularized incomplete gamma function, by series below a + 1 and continued fraction above. */
    static double igamc(double a, double x) {
        if (x <= 0) {
            return 1;
        }
        double scale = Math.exp(a * Math.log(x) - x - logGamma(a));
        if (x < a + 1) {
            double term = 1 / a;
            double sum = term;
            for (int i = 1; i < 100000 && Math.abs(term) > Math.abs(sum) * 1e-16; i++) {
                term *= x / (a + i);
                sum += term;
            }
            return 1 - sum * scale;
        }
        double tiny = 1e-300;
        double b = x + 1 - a;
        double c = 1 / tiny;
        double d = 1 / b;
        double h = d;
        for (int i = 1; i < 100000; i++) {
            double an = -i * (i - a);
            b += 2;
            d = an * d + b;
            d = 1 / (Math.abs(d) < tiny ? tiny : d);
            c = b + an / c;
            c = Math.abs(c) < tiny ? tiny : c;
            double step = d * c;
            h *= step;
            if (Math.abs(step - 1) < 1e-15) {
                break;
            }
        }
        return h * scale;
    }

    private static double logGamma(double x) {
        double[] coefficients = {76.18009172947146, -86.50532032941677, 24.01409824083091, -1.231739572450155,
                0.1208650973866179e-2, -0.5395239384953e-5};
        double y = x;
        double t = x + 5.5;
        t -= (x + 0.5) * Math.log(t);
        double series = 1.000000000190015;
        for (double coefficient : coefficients) {
            series += coefficient / ++y;
        }
        return -t + Math.log(2.5066282746310005 * series / x);
    }
}
