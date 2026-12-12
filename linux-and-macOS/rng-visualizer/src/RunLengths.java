import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

/** How many runs of equal bits there are of each length, compared with what random data gives. */
final class RunLengths extends Views.View {

    private static final Color ZEROS = new Color(0x3a6ea5);
    private static final Color ONES = new Color(0xd9730d);

    RunLengths() {
        super("Run-length histogram (streaks of equal bits, most significant bit of each byte first)");
    }

    /** Expected runs of one bit value: length k, or k and longer for the last column. */
    private static double expected(long bytes, int length) {
        double bits = 8.0 * bytes;
        return bits / Math.pow(2, length == Stats.LONGEST_BIN ? length + 1 : length + 2);
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        FontMetrics fm = g.getFontMetrics();
        g.setColor(getForeground());
        g.drawString(String.format("%,d bytes.  Longest run: %d zeros, %d ones.", data.bytes,
                data.longestRun[0], data.longestRun[1]), 0, fm.getAscent());
        g.setColor(ZEROS);
        g.fillRect(0, 24, 10, 10);
        g.setColor(ONES);
        g.fillRect(70, 24, 10, 10);
        g.setColor(getForeground());
        g.drawString("zeros", 14, 33);
        g.drawString("ones", 84, 33);
        g.setColor(Color.RED);
        g.drawLine(140, 29, 156, 29);
        g.setColor(getForeground());
        g.drawString("expected from random data", 162, 33);

        int left = 56;
        int column = (width - left) / Stats.LONGEST_BIN;
        int countsTop = 52;
        int countsHeight = (int) ((height - countsTop) * 0.54);
        drawCounts(g, fm, left, column, countsTop, countsHeight);
        drawDeviations(g, fm, left, column, countsTop + countsHeight + 64, height - 8);
    }

    private void drawCounts(Graphics2D g, FontMetrics fm, int left, int column, int top, int height) {
        double most = Math.max(10, expected(data.bytes, 1));
        for (long[] counts : data.runs) {
            for (long count : counts) {
                most = Math.max(most, count);
            }
        }
        int decades = (int) Math.ceil(Math.log10(most));
        int bottom = top + height;
        double perDecade = height / (double) decades;
        for (int decade = 0; decade <= decades; decade++) {
            int y = (int) (bottom - decade * perDecade);
            g.setColor(Color.LIGHT_GRAY);
            g.drawLine(left, y, left + column * Stats.LONGEST_BIN, y);
            g.setColor(getForeground());
            String label = "1e" + decade;
            g.drawString(label, left - 6 - fm.stringWidth(label), y + fm.getAscent() / 2 - 1);
        }
        int bar = Math.max(2, column * 2 / 5);
        for (int length = 1; length <= Stats.LONGEST_BIN; length++) {
            int x = left + (length - 1) * column;
            for (int bit = 0; bit < 2; bit++) {
                long count = data.runs[bit][length - 1];
                if (count > 0) {
                    int h = (int) Math.max(2, Math.log10(Math.max(1, count)) * perDecade);
                    g.setColor(bit == 0 ? ZEROS : ONES);
                    g.fillRect(x + column / 2 - bar + bit * bar, bottom - h, bar, h);
                }
            }
            double expected = expected(data.bytes, length);
            if (expected >= 1) {
                int y = (int) (bottom - Math.log10(expected) * perDecade);
                g.setColor(Color.RED);
                g.fillRect(x + column / 2 - bar, y - 1, 2 * bar, 2);
            }
            g.setColor(getForeground());
            String label = length == Stats.LONGEST_BIN ? length + "+" : Integer.toString(length);
            g.drawString(label, x + (column - fm.stringWidth(label)) / 2, bottom + fm.getAscent() + 2);
        }
        g.drawString("run length (bits); count on a logarithmic scale", left, bottom + 2 * fm.getHeight());
    }

    /** A logarithmic scale hides small differences, so they are also shown in standard deviations. */
    private void drawDeviations(Graphics2D g, FontMetrics fm, int left, int column, int top, int bottom) {
        int zero = (top + bottom) / 2;
        double scale = (bottom - top) / 20.0;
        g.setColor(getForeground());
        g.drawString("deviation (z), where at least 10 runs are expected; beyond ±10 is clipped", left, top - 4);
        for (int z : new int[] {-10, -3, 0, 3, 10}) {
            int y = (int) Math.round(zero - z * scale);
            g.setColor(Math.abs(z) == 3 ? new Color(0xd04040) : Color.LIGHT_GRAY);
            g.drawLine(left, y, left + column * Stats.LONGEST_BIN, y);
            g.setColor(getForeground());
            String label = Integer.toString(z);
            g.drawString(label, left - 6 - fm.stringWidth(label), y + fm.getAscent() / 2 - 1);
        }
        int bar = Math.max(2, column * 2 / 5);
        for (int length = 1; length <= Stats.LONGEST_BIN; length++) {
            double expected = expected(data.bytes, length);
            if (expected < 10) {
                continue;
            }
            for (int bit = 0; bit < 2; bit++) {
                double z = (data.runs[bit][length - 1] - expected) / Math.sqrt(expected);
                int h = (int) Math.round(Math.max(-10, Math.min(10, z)) * scale);
                g.setColor(bit == 0 ? ZEROS : ONES);
                g.fillRect(left + (length - 1) * column + column / 2 - bar + bit * bar,
                        Math.min(zero, zero - h), bar, Math.max(1, Math.abs(h)));
            }
        }
    }
}
