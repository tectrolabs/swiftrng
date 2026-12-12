import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.Arrays;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.Timer;

/** Stars over the mountains and falling meteorites, all placed and timed by the bytes. */
final class NightSky extends Views.View {

    static final int BYTES_NEEDED = 6000;
    private static final int PEAKS = 24;
    private static final int INTERVAL = 16;
    private static final int LONGEST_LIFE = 140;
    private static final int BLAST = 26;

    private final JButton again = new JButton("New sky");
    private byte[] seed;
    private long taken;
    private int cursor;
    private int frame;

    NightSky() {
        super("Night sky");
        setLayout(new BorderLayout());
        JPanel buttons = new JPanel(new FlowLayout());
        buttons.add(again);
        add(buttons, BorderLayout.SOUTH);
        again.setEnabled(false);
        again.addActionListener(e -> build());
        new Timer(33, e -> {
            if (seed != null && isShowing()) {
                frame++;
                repaint();
            }
        }).start();
    }

    void reset() {
        data = null;
        seed = null;
        taken = 0;
        again.setEnabled(false);
        repaint();
    }

    void offer(Stats.Snapshot snapshot, boolean finished) {
        data = snapshot;
        if (seed == null && (finished || snapshot.bytes >= BYTES_NEEDED)) {
            build();
        }
        again.setEnabled(seed != null && available() >= BYTES_NEEDED);
    }

    private long available() {
        return data.bytes - Math.max(taken, data.bytes - data.recent.length);
    }

    /** Takes the next unused bytes for a new sky. */
    private void build() {
        int length = (int) Math.min(BYTES_NEEDED, available());
        if (length <= 0 || seed != null && length < BYTES_NEEDED) {
            return;
        }
        long start = data.bytes - data.recent.length;
        int from = (int) (Math.max(taken, start) - start);
        seed = Arrays.copyOfRange(data.recent, from, from + length);
        taken = start + from + length;
        frame = 0;
        again.setEnabled(available() >= BYTES_NEEDED);
        repaint();
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        if (seed == null) {
            return;
        }
        cursor = 0;
        int stage = height - 40;
        g.clipRect(0, 0, width, stage);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x01020a), 0, stage, new Color(0x14204a)));
        g.fillRect(0, 0, width, stage);

        for (int i = 0; i < 550; i++) {
            double x = width * unit();
            double y = stage * 0.92 * unit();
            double size = unit();
            int tint = value();
            int phase = value();
            double twinkle = 0.7 + 0.3 * Math.sin(frame * (0.03 + tint / 3000.0) + phase);
            double r = 0.6 + 2.8 * size * size * size;
            Color color = tint < 40 ? new Color(255, 214, 170) : tint > 215 ? new Color(170, 200, 255) : Color.WHITE;
            if (r > 2.6) {
                glow(g, x, y, r * 3.5, color, (int) (90 * twinkle));
            }
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), (int) (235 * twinkle)));
            g.fill(new Ellipse2D.Double(x, y, r, r));
        }

        double[] ridge = new double[PEAKS + 1];
        for (int i = 0; i <= PEAKS; i++) {
            ridge[i] = stage * (0.80 + 0.13 * unit());
        }
        Path2D land = new Path2D.Double();
        land.moveTo(0, stage);
        for (int i = 0; i <= PEAKS; i++) {
            land.lineTo(width * i / (double) PEAKS, ridge[i]);
        }
        land.lineTo(width, stage);
        land.closePath();
        g.setColor(new Color(0x05070d));
        g.fill(land);

        int meteors = cursor;
        for (int k = Math.max(0, (frame - LONGEST_LIFE) / INTERVAL); k <= frame / INTERVAL; k++) {
            int room = seed.length - meteors - 9;
            cursor = room > 0 ? meteors + (k * 9) % room : k * 9;
            drawMeteor(g, frame - k * INTERVAL, width, stage, ridge);
        }
    }

    private void drawMeteor(Graphics2D g, int age, int width, int height, double[] ridge) {
        age -= below(INTERVAL);
        double startX = width * unit();
        double startY = -20 + height * 0.25 * unit();
        double slant = (unit() - 0.5) * 1.6;
        double speed = 6 + 9 * unit();
        boolean big = below(6) == 0;
        boolean burnsOut = !big && below(3) > 0;
        int fuse = 18 + below(30);
        if (age < 0) {
            return;
        }
        double dx = Math.sin(slant) * speed;
        double dy = Math.cos(slant) * speed;

        int end = 0;
        double x = startX;
        double y = startY;
        while (end < LONGEST_LIFE - BLAST - INTERVAL && y < groundAt(x, width, ridge)) {
            x += dx;
            y += dy;
            end++;
        }
        boolean lands = !burnsOut || end <= fuse;
        if (!lands) {
            end = fuse;
        }

        float thickness = big ? 5f : 2.2f;
        if (age <= end) {
            double headX = startX + dx * age;
            double headY = startY + dy * age;
            double tail = Math.min(age, big ? 20 : 12);
            double fade = lands ? 1 : Math.min(1, (end - age) / 8.0);
            g.setStroke(new BasicStroke(thickness, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (tail > 0) {
                g.setPaint(new GradientPaint((float) (headX - dx * tail), (float) (headY - dy * tail),
                        new Color(255, 120, 40, 0), (float) headX, (float) headY,
                        new Color(255, 225, 170, (int) (255 * fade))));
                g.draw(new Line2D.Double(headX - dx * tail, headY - dy * tail, headX, headY));
            }
            glow(g, headX, headY, thickness * 5, new Color(255, 190, 100), (int) (170 * fade));
            g.setColor(new Color(255, 250, 230, (int) (255 * fade)));
            g.fill(new Ellipse2D.Double(headX - thickness / 2, headY - thickness / 2, thickness, thickness));
        } else if (lands && age <= end + BLAST) {
            double hitX = startX + dx * end;
            double hitY = startY + dy * end;
            double part = (age - end) / (double) BLAST;
            double scale = big ? 2.2 : 1;
            glow(g, hitX, hitY, (25 + 45 * part) * scale, new Color(255, 160, 60), (int) (220 * (1 - part)));
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i < 9; i++) {
                double angle = Math.PI * (1.08 + 0.105 * i);
                double reach = 55 * scale * part * (0.6 + 0.4 * ((i * 7) % 5) / 4.0);
                double px = hitX + Math.cos(angle) * reach;
                double py = hitY + Math.sin(angle) * reach + 30 * part * part * scale;
                g.setColor(new Color(255, 200, 120, (int) (255 * (1 - part))));
                g.fill(new Ellipse2D.Double(px - 1.5, py - 1.5, 3, 3));
            }
        }
    }

    private static double groundAt(double x, int width, double[] ridge) {
        double at = Math.max(0, Math.min(PEAKS - 0.001, x / width * PEAKS));
        int i = (int) at;
        return ridge[i] + (ridge[i + 1] - ridge[i]) * (at - i);
    }

    private static void glow(Graphics2D g, double x, double y, double radius, Color color, int alpha) {
        g.setPaint(new RadialGradientPaint((float) x, (float) y, (float) radius, new float[] {0f, 1f},
                new Color[] {new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha),
                        new Color(color.getRed(), color.getGreen(), color.getBlue(), 0)}));
        g.fill(new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius));
    }

    private int value() {
        return seed[cursor++ % seed.length] & 0xff;
    }

    private int below(int n) {
        return value() * n >> 8;
    }

    private double unit() {
        return (value() << 8 | value()) / 65536.0;
    }
}
