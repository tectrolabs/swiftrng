import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

/** A path that steps up for every one bit and down for every zero bit. */
final class RandomWalk extends Views.View {

    RandomWalk() {
        super("Random walk (up for each 1 bit, down for each 0 bit)");
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        FontMetrics fm = g.getFontMetrics();
        long[] walk = data.walk;
        double bits = 8.0 * data.bytes;
        long end = walk[walk.length - 1];
        g.setColor(getForeground());
        g.drawString(String.format("%,d steps.  Now at %+,d, which is %+.2f times the typical distance "
                + "(square root of the steps).", 8 * data.bytes, end, end / Math.sqrt(bits)), 0, fm.getAscent());

        double reach = 3.5 * Math.sqrt(bits);
        for (long at : walk) {
            reach = Math.max(reach, Math.abs(at) * 1.05);
        }
        int left = 76;
        int top = fm.getHeight() + 12;
        int bottom = height - 2 * fm.getHeight() - 6;
        int plot = width - left - 4;
        int zero = (top + bottom) / 2;
        double scale = (bottom - top) / (2 * reach);
        g.setColor(Color.WHITE);
        g.fillRect(left, top, plot, bottom - top);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (int times : new int[] {-3, -2, 2, 3}) {
            Path2D envelope = new Path2D.Double();
            envelope.moveTo(left, zero);
            for (int x = 1; x <= plot; x++) {
                envelope.lineTo(left + x, zero - times * Math.sqrt(bits * x / plot) * scale);
            }
            g.setColor(Math.abs(times) == 3 ? new Color(0xd04040) : new Color(0xe8a0a0));
            g.draw(envelope);
        }
        g.setColor(Color.GRAY);
        g.drawLine(left, zero, left + plot, zero);

        Path2D path = new Path2D.Double();
        path.moveTo(left, zero);
        for (int i = 0; i < walk.length; i++) {
            double byteNumber = i < walk.length - 1 ? (i + 1.0) * data.walkStep : data.bytes;
            path.lineTo(left + plot * byteNumber / data.bytes, zero - walk[i] * scale);
        }
        g.setColor(new Color(0x1f5f99));
        g.setStroke(new BasicStroke(1.3f));
        g.draw(path);

        g.setColor(getForeground());
        for (int tick = -1; tick <= 1; tick++) {
            String label = String.format("%+,d", Math.round(tick * reach * 0.95));
            int y = (int) (zero - tick * reach * 0.95 * scale);
            g.drawString(tick == 0 ? "0" : label, left - 6 - fm.stringWidth(tick == 0 ? "0" : label),
                    y + fm.getAscent() / 2 - 1);
        }
        g.drawString("bits read.  A fair walk mostly stays between the outer red curves (3 typical distances).",
                left, bottom + fm.getHeight() + 2);
    }
}
