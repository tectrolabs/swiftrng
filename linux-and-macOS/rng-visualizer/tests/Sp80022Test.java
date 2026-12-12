import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Checks the SP 800-22 tests on the first million bits of e, the example sequence of the NIST
 * publication, and the Pass/FAIL rule and status messages on made-up data. Run with "./build.sh test".
 */
public class Sp80022Test {

    private static final int[] STATISTICS = {1, 1, 1, 1, 1, 1, 148, 1, 1, 1, 2, 1, 2, 8, 18};

    private static int failures;

    private interface PValues {
        double get(int test, int statistic, int sequence, Random random);
    }

    public static void main(String[] args) throws Exception {
        referenceValues();
        verdicts();
        shortReads();
        stopping();
        System.out.println(failures == 0 ? "All checks passed." : failures + " checks failed.");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(boolean passed, String name, String detail) {
        System.out.println((passed ? "ok    " : "FAIL  ") + name + "  " + detail);
        failures += passed ? 0 : 1;
    }

    /**
     * The values are those of SP 800-22 Rev. 1a, Appendix B, except for the overlapping template and
     * linear complexity tests, where this code uses exact probabilities.
     */
    private static void referenceValues() {
        List<double[]> r = Sp80022.run(bitsOfE(Sp80022.SEQUENCE_BITS));
        value("frequency", r.get(0)[0], 0.953749);
        value("block frequency", r.get(1)[0], 0.211072);
        value("runs", r.get(2)[0], 0.561917);
        value("longest run", r.get(3)[0], 0.718945);
        value("binary matrix rank", r.get(4)[0], 0.306156);
        value("discrete Fourier transform", r.get(5)[0], 0.847187);
        value("non-overlapping 000000001", r.get(6)[0], 0.078790);
        value("overlapping", r.get(7)[0], 0.159027);
        value("universal", r.get(8)[0], 0.282568);
        value("linear complexity", r.get(9)[0], 0.826194);
        value("serial", r.get(10)[0], 0.766182);
        value("approximate entropy", r.get(11)[0], 0.700073);
        value("cumulative sums forward", r.get(12)[0], 0.669887);
        value("cumulative sums reverse", r.get(12)[1], 0.724266);
        value("random excursions x=+1", r.get(13)[4], 0.786868);
        value("random excursions variant x=-1", r.get(14)[8], 0.826009);
    }

    private static void value(String name, double got, double expected) {
        check(Math.abs(got - expected) < 2e-6, name, String.format("%.6f, expected %.6f", got, expected));
    }

    /** e is the sum of 1/k!, found by binary splitting; its binary digits start with 10.1011... */
    private static byte[] bitsOfE(int count) {
        int precision = count + 64;
        double log2Factorial = 0;
        int terms = 1;
        while (log2Factorial < precision + 10) {
            log2Factorial += Math.log(++terms) / Math.log(2);
        }
        BigInteger[] sum = split(0, terms);
        String digits = sum[0].add(sum[1]).shiftLeft(precision).divide(sum[1]).toString(2);
        byte[] bits = new byte[count];
        for (int i = 0; i < count; i++) {
            bits[i] = (byte) (digits.charAt(i) - '0');
        }
        return bits;
    }

    private static BigInteger[] split(int from, int to) {
        if (to - from == 1) {
            return new BigInteger[] {BigInteger.ONE, BigInteger.valueOf(to)};
        }
        int middle = (from + to) / 2;
        BigInteger[] left = split(from, middle);
        BigInteger[] right = split(middle, to);
        return new BigInteger[] {left[0].multiply(right[1]).add(right[0]), left[1].multiply(right[1])};
    }

    private static void verdicts() throws Exception {
        verdict("all p-values fine", 57, 6, (t, i, s, r) -> fine(r), "Pass");
        verdict("one of two statistics always low", 57, 12,
                (t, i, s, r) -> t == 12 && i == 0 ? 0.001 : fine(r), "FAIL");
        verdict("one statistic low in 8 of 57", 57, 10,
                (t, i, s, r) -> t == 10 && i == 0 && s < 8 ? 0.005 : fine(r), "FAIL");
        verdict("one statistic slightly low", 57, 10,
                (t, i, s, r) -> t == 10 && i == 0 && s < 3 ? 0.005 : fine(r), "Pass, 1 of 2 low");
        verdict("one p-value of zero", 1, 12, (t, i, s, r) -> t == 12 && i == 0 ? 0 : fine(r), "FAIL");
        verdict("one template always low", 57, 6, (t, i, s, r) -> t == 6 && i == 0 ? 0.001 : fine(r), "FAIL");
        verdict("four templates slightly low", 57, 6,
                (t, i, s, r) -> t == 6 && i < 4 && s < 3 ? 0.005 : fine(r), "Pass, 4 of 148 low");
        verdict("short read, one of 8 low", 8, 0, (t, i, s, r) -> t == 0 && s == 0 ? 0.005 : fine(r),
                "Needs more data");
        verdict("short read, 3 of 8 low", 8, 0, (t, i, s, r) -> t == 0 && s < 3 ? 0.005 : fine(r), "FAIL");
        verdict("short read, one p-value near zero", 8, 0, (t, i, s, r) -> t == 0 && s == 0 ? 1e-9 : fine(r), "FAIL");
        verdict("full read, 5 of 57 low", 57, 0, (t, i, s, r) -> t == 0 && s < 5 ? 0.005 : fine(r), "FAIL");
        for (int sequences : new int[] {54, 55, 128}) {
            verdict("one p-value near zero among " + sequences, sequences, 0,
                    (t, i, s, r) -> t == 0 && s == 0 ? 1e-9 : fine(r), "FAIL, one p near 0");
        }
    }

    private static void shortReads() throws Exception {
        status("small file under a 16 MB limit", 2_000_000, true, "This read gave only 16;");
        status("full read", 16_000_000, true, "128 read.");
        status("limit of 4 MB, still reading", 1_000_000, false, "limited to 4 MB");
        status("read shorter than one sequence", 1000, true, "The read ended before");
    }

    private static void status(String name, int bytes, boolean ended, String expected) throws Exception {
        Sp80022Panel panel = new Sp80022Panel();
        Sp80022Panel.Session session = panel.reset(ended ? 16_000_000 : 4_000_000);
        session.add(new byte[bytes], bytes);
        if (ended) {
            session.end();
        }
        panel.summarize();
        String got = ((javax.swing.JLabel) field(panel, "status")).getText();
        check(got.contains(expected) && (bytes < 16_000_000 || !got.contains("only")), name, got);
    }

    private static void stopping() throws Exception {
        Sp80022Panel panel = new Sp80022Panel();
        Sp80022Panel.Session session = panel.reset(16_000_000);
        byte[] data = new byte[2_000_000];
        new Random(3).nextBytes(data);
        session.add(data, data.length);
        session.activate();
        check(!panel.idle(), "tests running", "");
        panel.stopTests();
        for (int waited = 0; !panel.idle() && waited < 600; waited++) {
            Thread.sleep(100);
        }
        panel.summarize();
        String got = ((javax.swing.JLabel) field(panel, "status")).getText();
        check(panel.idle() && got.contains("Stopped") && !got.contains("Working"), "Stop ends the tests", got);

        session = panel.reset(16_000_000);
        session.add(new byte[250_000], 250_000);
        session.activate();
        session.end();
        for (int waited = 0; !panel.idle() && waited < 600; waited++) {
            Thread.sleep(100);
        }
        panel.stopTests();
        got = ((javax.swing.JLabel) field(panel, "status")).getText();
        check(got.contains("This read gave only 2;"), "short read still noted after Stop", got);
    }

    private static double fine(Random random) {
        return 0.02 + 0.98 * random.nextDouble();
    }

    private static void verdict(String name, int sequences, int test, PValues values, String expected)
            throws Exception {
        Sp80022Panel panel = new Sp80022Panel();
        @SuppressWarnings("unchecked")
        List<List<double[]>> results = (List<List<double[]>>) field(field(panel, "session"), "results");
        Random random = new Random(5);
        for (int sequence = 0; sequence < sequences; sequence++) {
            List<double[]> result = new ArrayList<>();
            for (int t = 0; t < STATISTICS.length; t++) {
                double[] p = new double[STATISTICS[t]];
                for (int i = 0; i < p.length; i++) {
                    p[i] = values.get(t, i, sequence, random);
                }
                result.add(p);
            }
            results.add(result);
        }
        Method summarize = Sp80022Panel.class.getDeclaredMethod("summarize");
        summarize.setAccessible(true);
        summarize.invoke(panel);
        String got = (String) ((Object[][]) field(panel, "rows"))[test][6];
        check(got.startsWith(expected), name, got);
    }

    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
