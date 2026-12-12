import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.swing.BorderFactory;
import javax.swing.JPanel;

/** The drawings. Each one renders the snapshot it was last given. */
final class Views {

    private Views() {
    }

    abstract static class View extends JPanel {
        Stats.Snapshot data;

        View(String title) {
            setBorder(BorderFactory.createTitledBorder(title));
            setPreferredSize(new Dimension(520, 420));
        }

        void show(Stats.Snapshot snapshot) {
            data = snapshot;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (data == null || data.bytes == 0) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            java.awt.Insets in = getInsets();
            g2.translate(in.left + 6, in.top + 4);
            draw(g2, getWidth() - in.left - in.right - 12, getHeight() - in.top - in.bottom - 8);
            g2.dispose();
        }

        abstract void draw(Graphics2D g, int width, int height);
    }

    /** Draws a square image centered, filling the available room. */
    private static int[] drawSquare(Graphics2D g, BufferedImage image, int width, int height) {
        int size = Math.min(width, height);
        int x = (width - size) / 2;
        int y = (height - size) / 2;
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(image, x, y, size, size, null);
        return new int[] {x, y, size};
    }

    static final class Bitmap extends View {
        Bitmap() {
            super("Bitmap of the most recent bits (black = 1)");
        }

        @Override
        void draw(Graphics2D g, int width, int height) {
            int side = Stats.BITMAP_SIZE;
            BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < side * side; i++) {
                int color = 0xb8c4d8;
                if (i / 8 < data.recent.length) {
                    color = (data.recent[i / 8] >> (7 - i % 8) & 1) == 1 ? 0x000000 : 0xffffff;
                }
                image.setRGB(i % side, i / side, color);
            }
            drawSquare(g, image, width, height);
        }
    }

    static final class Histogram extends View {
        Histogram() {
            super("Byte value histogram (red = expected count)");
        }

        @Override
        void draw(Graphics2D g, int width, int height) {
            FontMetrics fm = g.getFontMetrics();
            double expected = data.bytes / 256.0;
            long max = 1;
            for (long count : data.histogram) {
                max = Math.max(max, count);
            }
            double top = Math.max(max, expected * 1.25);
            int plotHeight = height - 2 * fm.getHeight();
            int plotTop = fm.getHeight();
            g.setColor(new Color(0x3a6ea5));
            for (int value = 0; value < 256; value++) {
                int x0 = value * width / 256;
                int x1 = (value + 1) * width / 256;
                int h = (int) Math.round(data.histogram[value] / top * plotHeight);
                g.fillRect(x0, plotTop + plotHeight - h, Math.max(1, x1 - x0), h);
            }
            int line = plotTop + plotHeight - (int) Math.round(expected / top * plotHeight);
            g.setColor(Color.RED);
            g.drawLine(0, line, width, line);
            g.setColor(getForeground());
            g.drawString("max " + max + ", expected " + String.format("%.1f", expected), 0, fm.getAscent());
            g.drawString("0", 0, height - fm.getDescent());
            g.drawString("255", width - fm.stringWidth("255"), height - fm.getDescent());
        }
    }

    static final class Scatter extends View {
        Scatter() {
            super("Consecutive byte pairs (x = byte n, y = byte n+1)");
        }

        @Override
        void draw(Graphics2D g, int width, int height) {
            double full = Math.max(1.0, 2.0 * (data.bytes - 1) / 65536.0);
            BufferedImage image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < 65536; i++) {
                int gray = 255 - (int) Math.round(255 * Math.min(1.0, data.pairs[i] / full));
                image.setRGB(i >> 8, 255 - (i & 0xff), gray * 0x010101);
            }
            int[] box = drawSquare(g, image, width, height);
            g.setColor(Color.GRAY);
            g.drawRect(box[0], box[1], box[2], box[2]);
        }
    }

    static final class Readout extends View {
        private static final Color BALANCE = new Color(0x1f77b4);
        private static final Color CHI = new Color(0xd9730d);
        private static final Color SERIAL = new Color(0x2a8f3c);

        Readout() {
            super("Running statistics");
        }

        @Override
        void draw(Graphics2D g, int width, int height) {
            FontMetrics fm = g.getFontMetrics();
            int line = fm.getHeight();
            int y = fm.getAscent();
            g.setColor(getForeground());
            g.drawString(String.format("Bytes: %,d", data.bytes), 0, y);
            y += line;
            g.drawString(String.format("Ones: %.4f%% of bits (z = %+.2f)",
                    100 * data.onesFraction, data.balanceZ), 0, y);
            y += line;
            g.drawString(String.format("Mean byte: %.3f (ideal 127.5)", data.mean), 0, y);
            y += line;
            g.drawString(String.format("Entropy: %.6f bits per byte (ideal 8)", data.entropy), 0, y);
            y += line;
            g.drawString(data.bytes < 1280
                    ? "Chi-square: needs at least 1,280 bytes"
                    : String.format("Chi-square: %.1f, 255 df, p ≈ %.4f", data.chiSquare, data.chiP), 0, y);
            y += line;
            g.drawString(String.format("Serial correlation: %+.5f (ideal 0)", data.serialCorrelation), 0, y);
            y += line + 4;

            int legendX = 0;
            String[] names = {"bit balance", "chi-square", "serial correlation"};
            Color[] colors = {BALANCE, CHI, SERIAL};
            for (int i = 0; i < names.length; i++) {
                g.setColor(colors[i]);
                g.fillRect(legendX, y - 8, 10, 8);
                g.setColor(getForeground());
                g.drawString(names[i], legendX + 14, y);
                legendX += fm.stringWidth(names[i]) + 30;
            }
            y += 6;
            drawChart(g, y, width, height - y);
        }

        private void drawChart(Graphics2D g, int top, int width, int height) {
            if (height < 60) {
                return;
            }
            FontMetrics fm = g.getFontMetrics();
            int left = fm.stringWidth("-10") + 6;
            int plot = width - left;
            g.setColor(getForeground());
            g.drawString("z-score vs. bytes read; values beyond \u00b110 are clipped", left, top + fm.getAscent());
            top += fm.getHeight() + 6;
            height -= fm.getHeight() + 12;
            int zero = top + height / 2;
            double scale = height / 20.0;
            for (int z : new int[] {-10, -3, 0, 3, 10}) {
                int y = (int) Math.round(zero - z * scale);
                g.setColor(Math.abs(z) == 3 ? new Color(0xd04040) : Color.LIGHT_GRAY);
                g.drawLine(left, y, width, y);
                g.setColor(getForeground());
                g.drawString(Integer.toString(z), left - 4 - fm.stringWidth(Integer.toString(z)),
                        y + fm.getAscent() / 2);
            }
            if (data.history.size() < 2) {
                return;
            }
            long end = data.history.get(data.history.size() - 1).bytes;
            g.setStroke(new BasicStroke(1.5f));
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color[] colors = {BALANCE, CHI, SERIAL};
            for (int series = 0; series < 3; series++) {
                g.setColor(colors[series]);
                int lastX = 0;
                int lastY = 0;
                boolean started = false;
                for (Stats.Point p : data.history) {
                    double z = series == 0 ? p.balanceZ : series == 1 ? p.chiZ : p.serialZ;
                    int x = left + (int) (p.bytes * (double) plot / end);
                    int y = (int) Math.round(zero - Math.max(-10, Math.min(10, z)) * scale);
                    if (started) {
                        g.drawLine(lastX, lastY, x, y);
                    }
                    lastX = x;
                    lastY = y;
                    started = true;
                }
            }
        }
    }
}
