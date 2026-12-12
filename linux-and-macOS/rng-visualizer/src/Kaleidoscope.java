import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.Arrays;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.Timer;

/** One mirrored pattern of petals, glass shards, curves and jeweled rings, all chosen by the bytes. */
final class Kaleidoscope extends Views.View {

    static final int BYTES_NEEDED = 384;
    private static final int SPIN_FRAMES = 24;

    private final JButton toss = new JButton("Toss");
    private final Timer spinner = new Timer(30, e -> spin());
    private byte[] seed;
    private long taken;
    private int spinning;

    private int cursor;
    private Color[] palette;

    Kaleidoscope() {
        super("Kaleidoscope made from the bytes");
        setLayout(new BorderLayout());
        JPanel buttons = new JPanel(new FlowLayout());
        buttons.add(toss);
        add(buttons, BorderLayout.SOUTH);
        toss.setEnabled(false);
        toss.addActionListener(e -> {
            if (take()) {
                spinning = SPIN_FRAMES;
                spinner.start();
            }
        });
    }

    void reset() {
        data = null;
        seed = null;
        taken = 0;
        spinning = 0;
        spinner.stop();
        toss.setEnabled(false);
        repaint();
    }

    /** Remembers the newest bytes for later tosses, and makes the first pattern once there are enough. */
    void offer(Stats.Snapshot snapshot, boolean finished) {
        data = snapshot;
        if (seed == null && (finished || snapshot.bytes >= BYTES_NEEDED)) {
            take();
        }
        toss.setEnabled(seed != null && available() >= BYTES_NEEDED);
    }

    private long available() {
        return data.bytes - Math.max(taken, data.bytes - data.recent.length);
    }

    /** Takes the next unused bytes for a new pattern. */
    private boolean take() {
        int length = (int) Math.min(BYTES_NEEDED, available());
        if (length <= 0 || seed != null && length < BYTES_NEEDED) {
            return false;
        }
        long start = data.bytes - data.recent.length;
        int from = (int) (Math.max(taken, start) - start);
        seed = Arrays.copyOfRange(data.recent, from, from + length);
        taken = start + from + length;
        toss.setEnabled(available() >= BYTES_NEEDED);
        repaint();
        return true;
    }

    private void spin() {
        if (--spinning <= 0) {
            spinning = 0;
            spinner.stop();
        }
        repaint();
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        if (seed == null) {
            return;
        }
        height -= 40;
        cursor = 0;
        double radius = Math.min(width, height) / 2.0 - 2;
        int mirrors = 6 + below(3);
        makePalette();

        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.translate(width / 2.0, height / 2.0);
        double left = spinning / (double) SPIN_FRAMES;
        g.rotate(-2 * Math.PI * left * left);
        g.scale(1 - 0.3 * left * left, 1 - 0.3 * left * left);
        Ellipse2D disc = circle(0, 0, radius);
        g.setPaint(new RadialGradientPaint(0f, 0f, (float) radius, new float[] {0f, 0.6f, 1f},
                new Color[] {shade(palette[0], 0.45), shade(palette[1], 0.22), new Color(0x07070f)}));
        g.fill(disc);

        Graphics2D inner = (Graphics2D) g.create();
        inner.clip(disc);
        int start = cursor;
        for (int mirror = 0; mirror < mirrors; mirror++) {
            for (int flip = 1; flip >= -1; flip -= 2) {
                Graphics2D wedge = (Graphics2D) inner.create();
                wedge.rotate(2 * Math.PI * mirror / mirrors);
                wedge.scale(1, flip);
                cursor = start;
                drawWedge(wedge, radius * 0.93, Math.PI / mirrors);
                wedge.dispose();
            }
        }
        drawRosette(inner, radius, mirrors);
        inner.dispose();
        drawRim(g, radius, mirrors);
    }

    private void drawWedge(Graphics2D g, double radius, double sector) {
        for (int i = 0; i < 2; i++) {
            double length = radius * (0.95 - 0.35 * i) * (0.85 + 0.15 * unit());
            double spread = sector * (0.5 + 1.1 * unit());
            double tilt = sector * unit();
            Path2D petal = new Path2D.Double();
            petal.moveTo(0, 0);
            curve(petal, length * 0.3, tilt - spread, length * 0.8, tilt - spread * 0.6, length, tilt);
            curve(petal, length * 0.8, tilt + spread * 0.6, length * 0.3, tilt + spread, 0, 0);
            Color color = color();
            g.setPaint(new GradientPaint(0f, 0f, alpha(color, 20),
                    (float) (length * Math.cos(tilt)), (float) (length * Math.sin(tilt)), alpha(color, 150)));
            g.fill(petal);
            g.setStroke(new BasicStroke(1.2f));
            g.setColor(alpha(color.brighter(), 190));
            g.draw(petal);
        }

        for (int i = 0; i < 8; i++) {
            double distance = radius * Math.sqrt(unit());
            double angle = sector * unit();
            double x = distance * Math.cos(angle);
            double y = distance * Math.sin(angle);
            double size = radius * (0.05 + 0.09 * unit());
            int corners = 3 + below(3);
            double turn = 2 * Math.PI * unit();
            Path2D shard = new Path2D.Double();
            for (int c = 0; c < corners; c++) {
                double a = turn + 2 * Math.PI * c / corners;
                double r = size * (0.4 + 0.9 * unit());
                if (c == 0) {
                    shard.moveTo(x + r * Math.cos(a), y + r * Math.sin(a));
                } else {
                    shard.lineTo(x + r * Math.cos(a), y + r * Math.sin(a));
                }
            }
            shard.closePath();
            Color color = color();
            g.setPaint(new GradientPaint((float) (x - size), (float) (y - size), alpha(Color.WHITE, 130),
                    (float) (x + size * 0.4), (float) (y + size * 0.4), alpha(color, 165)));
            g.fill(shard);
            g.setStroke(new BasicStroke(0.8f));
            g.setColor(alpha(Color.WHITE, 90));
            g.draw(shard);
        }

        for (int i = 0; i < 2; i++) {
            Path2D thread = new Path2D.Double();
            double from = radius * unit();
            thread.moveTo(from, 0);
            curve(thread, radius * unit(), sector * unit() * 2, radius * unit(), -sector * unit(),
                    radius * unit(), sector);
            Color color = color();
            g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(alpha(color, 45));
            g.draw(thread);
            g.setStroke(new BasicStroke(1f));
            g.setColor(alpha(color.brighter(), 210));
            g.draw(thread);
        }

        int rings = 2;
        for (int i = 0; i < rings; i++) {
            drawRing(g, radius * (i + 0.6 + 0.6 * unit()) / (rings + 0.4), sector);
        }
    }

    private void drawRing(Graphics2D g, double distance, double sector) {
        Color color = color();
        int style = below(4);
        int count = 1 + below(2);
        double size = distance * sector / (count + 1) * (0.5 + 0.5 * unit());
        g.setStroke(new BasicStroke(1.3f));
        g.setColor(alpha(color, 170));
        g.draw(new Arc2D.Double(-distance, -distance, 2 * distance, 2 * distance,
                -Math.toDegrees(sector), Math.toDegrees(sector), Arc2D.OPEN));
        for (int k = 0; k <= count; k++) {
            double angle = sector * k / count;
            double x = distance * Math.cos(angle);
            double y = distance * Math.sin(angle);
            if (style == 0) {
                jewel(g, x, y, size * 0.55, color);
            } else if (style == 1) {
                g.setColor(alpha(color, 200));
                g.fill(star(x, y, size, size * 0.4, 4 + count, angle));
            } else if (style == 2) {
                g.setColor(alpha(color.brighter(), 190));
                g.draw(circle(x, y, size * 0.8));
                jewel(g, x, y, size * 0.25, color);
            } else {
                Path2D leaf = new Path2D.Double();
                double reach = distance + size * 1.8;
                double half = sector / count / 2;
                leaf.moveTo(x, y);
                curve(leaf, distance + size, angle - half, reach, angle - half / 3, reach, angle);
                curve(leaf, reach, angle + half / 3, distance + size, angle + half, distance, angle);
                g.setColor(alpha(color, 130));
                g.fill(leaf);
                g.setColor(alpha(Color.WHITE, 130));
                g.draw(leaf);
            }
        }
    }

    private void drawRosette(Graphics2D g, double radius, int mirrors) {
        for (int layer = 0; layer < 2; layer++) {
            double outer = radius * (0.18 - 0.08 * layer) * (0.85 + 0.3 * unit());
            Color color = color();
            Path2D shape = star(0, 0, outer, outer * (0.4 + 0.35 * unit()), mirrors, layer % 2 * Math.PI / mirrors);
            g.setPaint(new RadialGradientPaint(0f, 0f, (float) outer, new float[] {0f, 1f},
                    new Color[] {alpha(Color.WHITE, 220), alpha(color, 190)}));
            g.fill(shape);
            g.setStroke(new BasicStroke(1f));
            g.setColor(alpha(Color.WHITE, 180));
            g.draw(shape);
        }
        jewel(g, 0, 0, radius * 0.028, color());
    }

    private void drawRim(Graphics2D g, double radius, int mirrors) {
        g.setStroke(new BasicStroke((float) (radius * 0.05)));
        g.setColor(new Color(0x14141f));
        g.draw(circle(0, 0, radius * 0.97));
        int beads = mirrors * 4;
        Color first = color();
        Color second = color();
        for (int i = 0; i < beads; i++) {
            double angle = 2 * Math.PI * i / beads;
            jewel(g, radius * 0.97 * Math.cos(angle), radius * 0.97 * Math.sin(angle),
                    radius * (i % 2 == 0 ? 0.02 : 0.011), i % 2 == 0 ? first : second);
        }
        g.setStroke(new BasicStroke(1.5f));
        g.setColor(alpha(first.brighter(), 220));
        g.draw(circle(0, 0, radius));
        g.draw(circle(0, 0, radius * 0.94));
    }

    private static void jewel(Graphics2D g, double x, double y, double r, Color color) {
        if (r < 1) {
            return;
        }
        g.setPaint(new RadialGradientPaint((float) (x - r / 3), (float) (y - r / 3), (float) (r * 1.4),
                new float[] {0f, 0.45f, 1f}, new Color[] {Color.WHITE, color, shade(color, 0.35)}));
        g.fill(circle(x, y, r));
    }

    private static Ellipse2D circle(double x, double y, double r) {
        return new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r);
    }

    private static Path2D star(double x, double y, double outer, double inner, int points, double turn) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i < 2 * points; i++) {
            double a = turn + Math.PI * i / points;
            double r = i % 2 == 0 ? outer : inner;
            if (i == 0) {
                path.moveTo(x + r * Math.cos(a), y + r * Math.sin(a));
            } else {
                path.lineTo(x + r * Math.cos(a), y + r * Math.sin(a));
            }
        }
        path.closePath();
        return path;
    }

    /** Appends a cubic curve whose three points are given in polar form. */
    private static void curve(Path2D path, double r1, double a1, double r2, double a2, double r3, double a3) {
        path.curveTo(r1 * Math.cos(a1), r1 * Math.sin(a1), r2 * Math.cos(a2), r2 * Math.sin(a2),
                r3 * Math.cos(a3), r3 * Math.sin(a3));
    }

    private void makePalette() {
        float base = (float) unit();
        float[] offsets = below(2) == 0
                ? new float[] {0f, 0.08f, 0.16f, 0.5f, 0.58f}
                : new float[] {0f, 0.05f, 0.33f, 0.38f, 0.66f};
        palette = new Color[offsets.length];
        for (int i = 0; i < offsets.length; i++) {
            palette[i] = Color.getHSBColor(base + offsets[i], (float) (0.6 + 0.35 * unit()), 1f);
        }
    }

    private Color color() {
        return palette[below(palette.length)];
    }

    private static Color alpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }

    private static Color shade(Color c, double factor) {
        return new Color((int) (c.getRed() * factor), (int) (c.getGreen() * factor), (int) (c.getBlue() * factor));
    }

    private int next() {
        return seed[cursor++ % seed.length] & 0xff;
    }

    private int below(int n) {
        return next() * n >> 8;
    }

    private double unit() {
        return (next() << 8 | next()) / 65536.0;
    }
}
