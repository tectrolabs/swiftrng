import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

/** How strongly each bit agrees with the bit a given number of places earlier. */
final class Autocorrelation extends Views.View {

    /** Wider than 3 because 128 distances are checked at once. */
    private static final double LIMIT = 3.6;

    Autocorrelation() {
        super("Bit autocorrelation (most significant bit of each byte first)");
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        FontMetrics fm = g.getFontMetrics();
        g.setColor(getForeground());
        if (data.bitPairs == 0) {
            g.drawString("Needs at least 24 bytes.", 0, fm.getAscent());
            return;
        }
        double[] r = data.correlations;
        double root = Math.sqrt(data.bitPairs);
        int strongest = 0;
        int outside = 0;
        for (int i = 0; i < r.length; i++) {
            strongest = Math.abs(r[i]) > Math.abs(r[strongest]) ? i : strongest;
            outside += Math.abs(r[i] * root) > LIMIT ? 1 : 0;
        }
        g.drawString(String.format("%,d bit pairs per distance.  Beyond ±%.1f: %d of %d distances.",
                data.bitPairs, LIMIT, outside, r.length), 0, fm.getAscent());
        g.drawString(String.format("Strongest: distance %d, correlation %+.6f (z = %+.2f).", strongest + 1,
                r[strongest], r[strongest] * root), 0, fm.getAscent() + fm.getHeight());

        int left = 44;
        int top = 2 * fm.getHeight() + 26;
        int bottom = height - 2 * fm.getHeight() - 6;
        int zero = (top + bottom) / 2;
        double scale = (bottom - top) / 20.0;
        double column = (width - left - 4) / (double) r.length;
        g.drawString("z-score (standard deviations from no correlation); beyond ±10 is clipped", left, top - 8);
        for (double z : new double[] {-10, -LIMIT, 0, LIMIT, 10}) {
            int y = (int) Math.round(zero - z * scale);
            g.setColor(Math.abs(z) == LIMIT ? new Color(0xd04040) : Color.LIGHT_GRAY);
            g.drawLine(left, y, width - 4, y);
            g.setColor(getForeground());
            String label = z == Math.rint(z) ? Integer.toString((int) z) : Double.toString(z);
            g.drawString(label, left - 6 - fm.stringWidth(label), y + fm.getAscent() / 2 - 1);
        }
        for (int i = 0; i < r.length; i++) {
            double z = r[i] * root;
            int h = (int) Math.round(Math.max(-10, Math.min(10, z)) * scale);
            g.setColor(Math.abs(z) > LIMIT ? new Color(0xd04040) : new Color(0x3a6ea5));
            g.fillRect((int) (left + i * column), Math.min(zero, zero - h),
                    Math.max(1, (int) column - 1), Math.max(1, Math.abs(h)));
        }
        g.setColor(getForeground());
        for (int distance : new int[] {1, 16, 32, 48, 64, 80, 96, 112, 128}) {
            String label = Integer.toString(distance);
            g.drawString(label, (int) (left + (distance - 0.5) * column) - fm.stringWidth(label) / 2,
                    bottom + fm.getAscent() + 4);
        }
        g.drawString("distance between the compared bits", left, bottom + 2 * fm.getHeight() + 2);
    }
}
