/** Power spectrum of the bit stream (as +1 and -1), averaged over consecutive blocks. */
final class SpectrumAverage {

    static final int SIZE = 4096;

    private final double[] real = new double[SIZE];
    private final double[] imaginary = new double[SIZE];
    private final double[] sum = new double[SIZE / 2];
    private int filled;
    private long blocks;

    void add(int value) {
        for (int shift = 7; shift >= 0; shift--) {
            real[filled++] = (value >> shift & 1) == 1 ? 1 : -1;
        }
        if (filled == SIZE) {
            transform(real, imaginary);
            for (int k = 1; k <= SIZE / 2; k++) {
                sum[k - 1] += (real[k] * real[k] + imaginary[k] * imaginary[k]) / SIZE;
            }
            blocks++;
            filled = 0;
            java.util.Arrays.fill(imaginary, 0);
        }
    }

    long blocks() {
        return blocks;
    }

    /** Average power at frequencies 1/SIZE to 1/2 cycles per bit; random bits give 1 everywhere. */
    double[] average() {
        double[] average = new double[sum.length];
        for (int i = 0; blocks > 0 && i < sum.length; i++) {
            average[i] = sum[i] / blocks;
        }
        return average;
    }

    /** In-place radix-2 fast Fourier transform. */
    static void transform(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) {
                j ^= bit;
            }
            j |= bit;
            if (i < j) {
                double t = re[i];
                re[i] = re[j];
                re[j] = t;
                t = im[i];
                im[i] = im[j];
                im[j] = t;
            }
        }
        for (int length = 2; length <= n; length <<= 1) {
            double angle = -2 * Math.PI / length;
            double stepRe = Math.cos(angle);
            double stepIm = Math.sin(angle);
            for (int start = 0; start < n; start += length) {
                double wRe = 1;
                double wIm = 0;
                for (int k = start; k < start + length / 2; k++) {
                    int other = k + length / 2;
                    double tRe = re[other] * wRe - im[other] * wIm;
                    double tIm = re[other] * wIm + im[other] * wRe;
                    re[other] = re[k] - tRe;
                    im[other] = im[k] - tIm;
                    re[k] += tRe;
                    im[k] += tIm;
                    double next = wRe * stepRe - wIm * stepIm;
                    wIm = wRe * stepIm + wIm * stepRe;
                    wRe = next;
                }
            }
        }
    }
}
