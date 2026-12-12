import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

/** Plots the averaged spectrum. A repeating disturbance shows as a spike at its frequency. */
final class SpectrumView extends Views.View {

    /** Standard deviations for the limits, wide because some two thousand frequencies are checked at once. */
    private static final double LIMIT_Z = 4.3;

    SpectrumView() {
        super("Frequency spectrum of the bit stream");
    }

    /** Wilson-Hilferty approximation of the limit for an average of exponential variables. */
    private static double limit(long blocks, double z) {
        double v = 1.0 / (9 * blocks);
        return Math.pow(Math.max(0, 1 - v + z * Math.sqrt(v)), 3);
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        FontMetrics fm = g.getFontMetrics();
        g.setColor(getForeground());
        if (data.spectrumBlocks == 0) {
            g.drawString("Needs at least " + SpectrumAverage.SIZE / 8 + " bytes.", 0, fm.getAscent());
            return;
        }
        double[] power = data.spectrum;
        double upper = limit(data.spectrumBlocks, LIMIT_Z);
        double lower = limit(data.spectrumBlocks, -LIMIT_Z);
        int above = 0;
        int below = 0;
        int peak = 0;
        double least = power[0];
        for (int i = 0; i < power.length; i++) {
            above += power[i] > upper ? 1 : 0;
            below += power[i] < lower ? 1 : 0;
            least = Math.min(least, power[i]);
            peak = power[i] > power[peak] ? i : peak;
        }
        double frequency = (peak + 1) / (double) SpectrumAverage.SIZE;
        g.drawString(String.format("%,d blocks of %,d bits.  Frequencies above the upper limit: %d, below the "
                + "lower limit: %d.", data.spectrumBlocks, SpectrumAverage.SIZE, above, below), 0, fm.getAscent());
        g.drawString(String.format("Highest: %.3f at %.5f cycles per bit (period %.1f bits).", power[peak],
                frequency, 1 / frequency), 0, fm.getAscent() + fm.getHeight());

        double top = Math.max(power[peak], upper);
        double bottom = Math.min(least, lower);
        double margin = (top - bottom) * 0.08;
        top += margin;
        bottom = Math.max(0, bottom - margin);
        int left = 56;
        int plotTop = 2 * fm.getHeight() + 10;
        int plotWidth = width - left - 4;
        int plotHeight = height - plotTop - 2 * fm.getHeight() - 6;
        if (plotWidth < 50 || plotHeight < 50) {
            return;
        }
        double scale = plotHeight / (top - bottom);
        int base = plotTop + plotHeight;

        g.setColor(Color.WHITE);
        g.fillRect(left, plotTop, plotWidth, plotHeight);
        g.setColor(new Color(0x3a6ea5));
        for (int x = 0; x < plotWidth; x++) {
            int from = x * power.length / plotWidth;
            int to = Math.max(from + 1, (x + 1) * power.length / plotWidth);
            double low = power[from];
            double high = power[from];
            for (int i = from; i < to && i < power.length; i++) {
                low = Math.min(low, power[i]);
                high = Math.max(high, power[i]);
            }
            g.drawLine(left + x, (int) (base - (high - bottom) * scale), left + x,
                    (int) (base - (low - bottom) * scale));
        }
        double[] levels = {lower, 1, upper};
        for (int i = 0; i < levels.length; i++) {
            int y = (int) (base - (levels[i] - bottom) * scale);
            g.setColor(i == 1 ? Color.GRAY : new Color(0xd04040));
            g.drawLine(left, y, left + plotWidth, y);
            g.setColor(getForeground());
            String label = String.format("%.3f", levels[i]);
            if (i == 1 || (upper - 1) * scale >= fm.getHeight()) {
                g.drawString(label, left - 6 - fm.stringWidth(label), y + fm.getAscent() / 2 - 1);
            }
        }
        for (int tick = 0; tick <= 5; tick++) {
            String label = String.format("%.1f", tick / 10.0);
            int x = left + plotWidth * tick / 5;
            g.drawString(label, Math.min(x - fm.stringWidth(label) / 2, width - fm.stringWidth(label)),
                    base + fm.getAscent() + 3);
        }
        g.drawString("frequency (cycles per bit).  Random data: average power 1, within the red limits.", left,
                base + 2 * fm.getHeight() + 2);
    }
}
