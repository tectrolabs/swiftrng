import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

/** Runs the SP 800-22 tests on consecutive million-bit sequences and summarizes the results as NIST does. */
final class Sp80022Panel extends JPanel {

    private static final int SEQUENCE_BYTES = Sp80022.SEQUENCE_BITS / 8;
    private static final int MAX_SEQUENCES = 200;
    private static final int UNIFORMITY_SEQUENCES = 55;
    private static final double UNIFORMITY_LIMIT = 0.0001;
    private static final String FAIL = "FAIL";
    private static final double GROSS_RISK = 0.001;
    private static final String[] COLUMNS = {"Test", "p-values", "Latest p (lowest)", "Passed (worst statistic)",
            "Needed",
            "Uniformity p", "Result"};

    private static final int WORKERS = (int) Math.max(1, Math.min(Runtime.getRuntime().maxMemory() / 250_000_000L,
            Math.min(4, Runtime.getRuntime().availableProcessors() - 1)));
    private static final long FULL_CHECK_BYTES = 16_000_000;
    private static final long FULL_CHECK_SEQUENCES = FULL_CHECK_BYTES / SEQUENCE_BYTES;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(WORKERS, task -> {
        Thread worker = new Thread(task, "sp800-22");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY);
        return worker;
    });

    /** The sequences and results of one read. */
    static final class Session {
        private final byte[] pending = new byte[SEQUENCE_BYTES];
        private int filled;
        private int accepted;
        private final Deque<Integer> waitingNumbers = new ArrayDeque<>();
        private final Deque<byte[]> waiting = new ArrayDeque<>();
        private final List<List<double[]>> results = new ArrayList<>();
        private int running;
        private int finished;
        private boolean active;
        private boolean cancelled;
        private boolean stopped;
        private String error;
        private long limit;
        private boolean ended;

        synchronized void add(byte[] data, int length) {
            for (int at = 0; at < length && accepted < MAX_SEQUENCES && !stopped; ) {
                int count = Math.min(length - at, SEQUENCE_BYTES - filled);
                System.arraycopy(data, at, pending, filled, count);
                filled += count;
                at += count;
                if (filled == SEQUENCE_BYTES) {
                    waiting.add(pending.clone());
                    waitingNumbers.add(accepted++);
                    results.add(null);
                    filled = 0;
                }
            }
            if (active) {
                startWorkers();
            }
        }

        synchronized void end() {
            ended = true;
        }

        synchronized void activate() {
            active = true;
            startWorkers();
        }

        /** Leaves out every sequence whose test has not begun; the results so far are kept. */
        synchronized void stop() {
            stopped = true;
            waiting.clear();
            waitingNumbers.clear();
        }

        synchronized void cancel() {
            cancelled = true;
            waiting.clear();
            waitingNumbers.clear();
        }

        synchronized boolean idle() {
            return !active || error != null || waiting.isEmpty() && running == 0;
        }

        private void startWorkers() {
            while (running < WORKERS && !waiting.isEmpty() && !cancelled) {
                byte[] sequence = waiting.poll();
                int number = waitingNumbers.poll();
                running++;
                POOL.execute(() -> test(sequence, number));
            }
        }

        private void test(byte[] sequence, int number) {
            synchronized (this) {
                if (cancelled || stopped) {
                    running--;
                    return;
                }
            }
            List<double[]> result = null;
            String failure = null;
            try {
                byte[] bits = new byte[Sp80022.SEQUENCE_BITS];
                for (int i = 0; i < bits.length; i++) {
                    bits[i] = (byte) (sequence[i / 8] >> (7 - i % 8) & 1);
                }
                result = Sp80022.run(bits);
            } catch (RuntimeException | OutOfMemoryError e) {
                failure = e.toString();
            }
            synchronized (this) {
                running--;
                if (result == null) {
                    error = failure;
                } else {
                    results.set(number, result);
                    finished++;
                    startWorkers();
                }
            }
        }
    }

    private Session session = new Session();
    private final JLabel status = new JLabel();
    private final Object[][] rows = new Object[Sp80022.NAMES.length][COLUMNS.length];
    private final AbstractTableModel model = new AbstractTableModel() {
        @Override
        public int getRowCount() {
            return rows.length;
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            return rows[row][column];
        }
    };

    Sp80022Panel() {
        super(new BorderLayout());
        setBorder(BorderFactory.createTitledBorder("NIST SP 800-22 tests on sequences of 1,000,000 bits"));
        JTable table = new JTable(model);
        table.setRowHeight(table.getRowHeight() + 6);
        int[] widths = {200, 110, 100, 170, 70, 140, 140};
        for (int column = 0; column < widths.length; column++) {
            table.getColumnModel().getColumn(column).setPreferredWidth(widths[column]);
        }
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focused,
                    int row, int column) {
                super.getTableCellRendererComponent(t, value, selected, focused, row, column);
                setHorizontalAlignment(column == 0 ? LEFT : CENTER);
                if (!selected) {
                    setBackground(String.valueOf(rows[row][6]).startsWith(FAIL) ? new Color(0xffd6d6) : t.getBackground());
                }
                return this;
            }
        });
        status.setBorder(BorderFactory.createEmptyBorder(4, 6, 8, 6));
        add(status, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        JLabel note = new JLabel("<html>Each statistic needs enough p-values of at least 0.01 and, from 55 sequences on, an even "
                + "spread (uniformity p at least 0.0001).<br>A test with many statistics may have a few slightly low by chance, but none far below.<br>Repeat a narrow failure of the Fourier test: SP 800-22 assumes an inexact variance for it.<br>Below 55 sequences only a result far outside chance fails.<br>Good data fails a "
                + "single p-value about 1% of the time, so judge on 55 sequences or more (7 MB; 16 MB for the random excursions tests).<br>Passing does not "
                + "prove randomness and is not NIST certification.</html>");
        note.setBorder(BorderFactory.createEmptyBorder(8, 6, 4, 6));
        add(note, BorderLayout.SOUTH);
        summarize();
        new Timer(500, e -> {
            if (isShowing()) {
                session.activate();
                summarize();
            }
        }).start();
    }

    Session reset(long limit) {
        session.cancel();
        session = new Session();
        session.limit = limit;
        summarize();
        return session;
    }

    boolean idle() {
        return session.idle();
    }

    void stopTests() {
        session.stop();
        summarize();
    }

    void summarize() {
        synchronized (session) {
            for (int test = 0; test < Sp80022.NAMES.length; test++) {
                summarize(test);
            }
            if (session.error != null) {
                status.setText("The tests stopped: " + session.error);
            } else if (session.accepted == 0) {
                status.setText(String.format("%s %,d bytes for the first sequence.",
                        session.ended ? "The read ended before the" : "Needs", SEQUENCE_BYTES));
            } else {
                status.setText(String.format("Sequences tested: %d of %d read%s.%s", session.finished,
                        session.accepted,
                        session.accepted == MAX_SEQUENCES ? " (only the first " + MAX_SEQUENCES + " are tested)" : "",
                        session.finished == session.accepted ? ""
                                : session.stopped ? "  Stopped; the rest were not tested." : "  Working\u2026"));
                if (!(session.stopped && session.finished < session.accepted) && session.ended && session.accepted < FULL_CHECK_SEQUENCES) {
                    status.setText(status.getText() + String.format("  This read gave only %d; every check needs "
                            + "about %d (16 MB).", session.accepted, FULL_CHECK_SEQUENCES));
                } else if (!session.stopped && !session.ended && session.limit > 0 && session.limit < FULL_CHECK_BYTES) {
                    status.setText(status.getText() + String.format("  This read is limited to %s MB; set 16 and "
                            + "press Start for every check.", trimmed(session.limit / 1e6)));
                }
            }
        }
        model.fireTableRowsUpdated(0, rows.length - 1);
    }

    private static String trimmed(double value) {
        return new java.math.BigDecimal(String.format(java.util.Locale.ROOT, "%.3f", value))
                .stripTrailingZeros().toPlainString();
    }

    /** How many of a test's statistics may fall short by chance, at a 1% risk, if they were independent. */
    private static int byChance(int statistics, int sequences, int required) {
        double chance = 1 - cumulative(sequences, Sp80022.ALPHA, sequences - required);
        int allowed = 0;
        while (allowed < statistics && 1 - cumulative(statistics, chance, allowed) >= 0.01) {
            allowed++;
        }
        return allowed;
    }

    /** Probability of at most k successes in n trials. */
    private static double cumulative(int n, double p, int k) {
        double term = Math.pow(1 - p, n);
        double sum = term;
        for (int i = 1; i <= k; i++) {
            term *= (n - i + 1.0) / i * p / (1 - p);
            sum += term;
        }
        return Math.min(1, sum);
    }

    private void summarize(int test) {
        List<double[]> done = new ArrayList<>();
        int skipped = 0;
        for (List<double[]> result : session.results) {
            if (result != null) {
                if (result.get(test).length == 0) {
                    skipped++;
                } else {
                    done.add(result.get(test));
                }
            }
        }
        Object[] row = rows[test];
        Arrays.fill(row, "");
        row[0] = Sp80022.NAMES[test];
        if (done.isEmpty()) {
            row[6] = skipped > 0 ? "Not applicable" : "";
            return;
        }
        int each = done.get(0).length;
        int sequences = done.size();
        double needed = 1 - Sp80022.ALPHA - 3 * Math.sqrt(Sp80022.ALPHA * (1 - Sp80022.ALPHA) / sequences);
        int fewest = sequences;
        int low = 0;
        double worst = 1;
        boolean gross = false;
        for (int i = 0; i < each; i++) {
            int good = 0;
            int[] bins = new int[10];
            for (double[] p : done) {
                gross |= p[i] < GROSS_RISK / ((double) each * sequences);
                good += p[i] >= Sp80022.ALPHA ? 1 : 0;
                bins[Math.min(9, (int) (p[i] * 10))]++;
            }
            fewest = Math.min(fewest, good);
            double uniformity = 1;
            if (sequences >= UNIFORMITY_SEQUENCES) {
                double chi = 0;
                for (int count : bins) {
                    double expected = sequences / 10.0;
                    chi += (count - expected) * (count - expected) / expected;
                }
                uniformity = Sp80022.igamc(4.5, chi / 2);
                worst = Math.min(worst, uniformity);
            }
            low += good < needed * sequences || uniformity < UNIFORMITY_LIMIT ? 1 : 0;
            int failures = sequences - good;
            gross |= failures > 0 && 1 - cumulative(sequences, Sp80022.ALPHA, failures - 1) < GROSS_RISK / each
                    || uniformity < UNIFORMITY_LIMIT / each;
        }
        row[1] = each == 1 ? "1" : each + " per sequence";
        row[2] = String.format("%.6f", Arrays.stream(done.get(sequences - 1)).min().getAsDouble());
        row[3] = String.format("%,d of %,d (%.1f%%)", fewest, sequences, 100.0 * fewest / sequences);
        row[4] = String.format("\u2265 %.1f%%", 100 * needed);
        row[5] = sequences < UNIFORMITY_SEQUENCES ? "needs " + UNIFORMITY_SEQUENCES + " sequences"
                : String.format("%.4f%s", worst, each > 1 ? " (lowest)" : "");
        int allowed = each == 1 ? 0 : byChance(each, sequences, (int) Math.ceil(needed * sequences));
        String detail = each > 1 && low > 0 ? ", " + low + " of " + each + " low" : "";
        boolean few = sequences < UNIFORMITY_SEQUENCES;
        if (gross && low == 0) {
            detail = ", one p near 0";
        }
        String verdict = gross ? FAIL : low <= allowed ? "Pass" : few ? "Needs more data" : FAIL;
        row[6] = verdict + detail;
    }
}
