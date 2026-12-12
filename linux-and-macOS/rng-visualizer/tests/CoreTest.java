import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * Checks the running statistics against direct calculations, the reading of the device list and the
 * retrying of a busy device.
 * Run with "./build.sh test".
 */
public class CoreTest {

    private static int failures;

    public static void main(String[] args) throws Exception {
        byte[] data = new byte[300_005];
        new Random(42).nextBytes(data);
        Stats stats = new Stats();
        for (int at = 0; at < data.length; at += 1000) {
            int length = Math.min(1000, data.length - at);
            byte[] part = java.util.Arrays.copyOfRange(data, at, at + length);
            stats.add(part, length);
        }
        Stats.Snapshot snapshot = stats.snapshot();
        int[] bits = new int[data.length * 8];
        for (int i = 0; i < bits.length; i++) {
            bits[i] = data[i / 8] >> (7 - i % 8) & 1;
        }

        counts(data, bits, snapshot);
        runLengths(bits, snapshot);
        autocorrelation(bits, snapshot);
        randomWalk(data, snapshot);
        fourierTransform();
        deviceListing();
        busyDevice();
        retries();

        System.out.println(failures == 0 ? "All checks passed." : failures + " checks failed.");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(String name, boolean passed) {
        System.out.println((passed ? "ok    " : "FAIL  ") + name);
        failures += passed ? 0 : 1;
    }

    private static void counts(byte[] data, int[] bits, Stats.Snapshot snapshot) {
        long[] histogram = new long[256];
        for (byte value : data) {
            histogram[value & 0xff]++;
        }
        long ones = 0;
        for (int bit : bits) {
            ones += bit;
        }
        double chi = 0;
        double entropy = 0;
        for (long count : histogram) {
            double expected = data.length / 256.0;
            chi += (count - expected) * (count - expected) / expected;
            double share = (double) count / data.length;
            entropy -= count == 0 ? 0 : share * Math.log(share) / Math.log(2);
        }
        check("histogram", java.util.Arrays.equals(histogram, snapshot.histogram));
        check("share of ones", Math.abs(snapshot.onesFraction - (double) ones / bits.length) < 1e-12);
        check("chi-square", Math.abs(snapshot.chiSquare - chi) < 1e-9);
        check("entropy", Math.abs(snapshot.entropy - entropy) < 1e-9);
    }

    private static void runLengths(int[] bits, Stats.Snapshot snapshot) {
        long[][] runs = new long[2][Stats.LONGEST_BIN];
        int[] longest = new int[2];
        int length = 0;
        for (int i = 0; i < bits.length; i++) {
            length++;
            longest[bits[i]] = Math.max(longest[bits[i]], length);
            if (i + 1 < bits.length && bits[i + 1] != bits[i]) {
                runs[bits[i]][Math.min(length, Stats.LONGEST_BIN) - 1]++;
                length = 0;
            }
        }
        check("run lengths", java.util.Arrays.deepEquals(runs, snapshot.runs));
        check("longest runs", java.util.Arrays.equals(longest, snapshot.longestRun));
    }

    /** Compares the first and last lags, those around a 64-bit word, and a few between. */
    private static void autocorrelation(int[] bits, Stats.Snapshot snapshot) {
        int end = bits.length / 64 * 64;
        boolean matches = snapshot.bitPairs == end - 128;
        for (int lag : new int[] {1, 2, 17, 63, 64, 65, 100, 127, 128}) {
            long sum = 0;
            for (int i = 128; i < end; i++) {
                sum += (2 * bits[i] - 1) * (2 * bits[i - lag] - 1);
            }
            matches &= Math.abs(snapshot.correlations[lag - 1] - (double) sum / (end - 128)) < 1e-12;
        }
        check("autocorrelation", matches);
    }

    private static void randomWalk(byte[] data, Stats.Snapshot snapshot) {
        long position = 0;
        int point = 0;
        boolean matches = true;
        for (int i = 0; i < data.length; i++) {
            position += 2 * Integer.bitCount(data[i] & 0xff) - 8;
            if ((i + 1) % snapshot.walkStep == 0) {
                matches &= snapshot.walk[point++] == position;
            }
        }
        check("random walk", matches && snapshot.walk.length == point + 1 && snapshot.walk[point] == position);
    }

    private static void fourierTransform() {
        int n = 256;
        Random random = new Random(1);
        double[] input = new double[n];
        for (int i = 0; i < n; i++) {
            input[i] = random.nextBoolean() ? 1 : -1;
        }
        double[] real = input.clone();
        double[] imaginary = new double[n];
        SpectrumAverage.transform(real, imaginary);
        double worst = 0;
        for (int k = 0; k < n; k++) {
            double a = 0;
            double b = 0;
            for (int t = 0; t < n; t++) {
                a += input[t] * Math.cos(-2 * Math.PI * k * t / n);
                b += input[t] * Math.sin(-2 * Math.PI * k * t / n);
            }
            worst = Math.max(worst, Math.max(Math.abs(a - real[k]), Math.abs(b - imaginary[k])));
        }
        check("Fourier transform", worst < 1e-9);
    }

    private static void busyDevice() {
        check("busy device is worth another try", ByteSource.couldNotOpen(
                "tool failed (exit 255): Could not open serial device: /dev/ttyACM0. ."));
        check("failed health test is not retried", !ByteSource.couldNotOpen(
                "tool failed (exit 255): Too many failures detected in repetition count test"));
    }

    private static void retries() throws Exception {
        Path folder = Files.createTempDirectory("retry-test");
        Path tool = folder.resolve("swrng");
        Path runs = folder.resolve("runs");
        String busy = "echo 'Could not open serial device: stand-in' >&2; exit 255";

        standIn(tool, runs, "[ $(wc -l < '" + runs + "') -le 2 ] && { " + busy + "; }\nhead -c 100 /dev/zero");
        check("busy twice, then read", read(tool) == 100 && Files.readAllLines(runs).size() == 3);

        standIn(tool, runs, busy);
        check("busy for good, two retries", read(tool) == -1 && Files.readAllLines(runs).size() == 3);

        standIn(tool, runs, "head -c 100 /dev/zero\n" + busy);
        check("no retry once data has arrived", read(tool) == -1 && Files.readAllLines(runs).size() == 1);

        Files.delete(tool);
        Files.delete(runs);
        Files.delete(folder);
    }

    private static void standIn(Path tool, Path runs, String body) throws IOException {
        Files.writeString(tool, "#!/bin/sh\n[ \"$1\" = \"-ld\" ] && exit 0\necho run >> '" + runs + "'\n" + body + "\n");
        tool.toFile().setExecutable(true);
        Files.writeString(runs, "");
    }

    /** The number of bytes read through the stand-in, or -1 if the read ended with an error. */
    private static int read(Path tool) throws IOException {
        try (ByteSource source = ByteSource.describedSwiftrng(tool.toFile(), "default", 0, 100, description -> { })) {
            byte[] buffer = new byte[64];
            int total = 0;
            for (int n = source.read(buffer, 64); n >= 0; n = source.read(buffer, 64)) {
                total += n;
            }
            return total;
        } catch (IOException e) {
            return -1;
        }
    }

    private static void deviceListing() {
        String listing = "\n{DevNum=0 DevModel=SWRNGPRO DevVer=V2.3 DevS/N=ABC123}\n";
        check("device in the listing", "SWRNGPRO, version V2.3, S/N ABC123".equals(ByteSource.parseDevice(listing, 0)));
        check("device not in the listing", ByteSource.parseDevice(listing, 1) == null);
        check("device that cannot be opened", ByteSource.parseDevice("\n{DevNum=0 DevModel= DevVer= DevS/N=}\n", 0) == null);
    }
}
