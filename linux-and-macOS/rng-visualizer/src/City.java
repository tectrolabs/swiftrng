import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.Arrays;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.Timer;

/** A busy day in town: the buildings, cars, planes and people all come from the bytes. */
final class City extends Views.View {

    static final int BYTES_NEEDED = 1000;

    private final JButton again = new JButton("New city");
    private byte[] seed;
    private long taken;
    private int cursor;
    private int frame;

    City() {
        super("City: cars, planes and people from the bytes");
        setLayout(new BorderLayout());
        JPanel buttons = new JPanel(new FlowLayout());
        buttons.add(again);
        add(buttons, BorderLayout.SOUTH);
        again.setEnabled(false);
        again.addActionListener(e -> build());
        new Timer(40, e -> {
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

    /** Takes the next unused bytes for a new city. */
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

        g.setPaint(new GradientPaint(0, 0, new Color(0x5aa9ee), 0, stage * 0.65f, new Color(0xd8efff)));
        g.fillRect(0, 0, width, stage);
        double sunX = width * (0.1 + 0.8 * unit());
        g.setColor(new Color(0xffd94a));
        g.fillOval((int) sunX - 28, stage / 12, 56, 56);
        drawClouds(g, width, stage);
        drawPlanes(g, width, stage);
        drawBuildings(g, width, stage);

        int pavement = stage * 66 / 100;
        int road = stage * 76 / 100;
        g.setColor(new Color(0xbfbab0));
        g.fillRect(0, pavement, width, road - pavement);
        g.setColor(new Color(0x45474d));
        g.fillRect(0, road, width, stage - road);
        g.setColor(new Color(0xf3f3f3));
        int middle = road + (stage - road) / 2;
        for (int x = 0; x < width; x += 60) {
            g.fillRect(x, middle - 2, 32, 4);
        }
        drawPeople(g, width, pavement, road);
        drawCars(g, width, road + (middle - road) * 80 / 100, -1);
        drawCars(g, width, middle + (stage - middle) * 82 / 100, 1);
    }

    /** Position of something moving at a steady speed that leaves one side and returns on the other. */
    private double travel(double start, double speed, int width, int margin) {
        double span = width + 2.0 * margin;
        return ((start * span + speed * frame) % span + span) % span - margin;
    }

    private void drawClouds(Graphics2D g, int width, int height) {
        g.setColor(new Color(255, 255, 255, 220));
        for (int i = 0; i < 4; i++) {
            int x = (int) travel(unit(), 0.2 + 0.4 * unit(), width, 90);
            int y = (int) (height * (0.05 + 0.3 * unit()));
            g.fillOval(x - 45, y, 60, 28);
            g.fillOval(x - 20, y - 14, 48, 40);
            g.fillOval(x, y, 56, 28);
        }
    }

    private void drawPlanes(Graphics2D g, int width, int height) {
        int planes = 2 + below(2);
        for (int i = 0; i < planes; i++) {
            int direction = below(2) == 0 ? 1 : -1;
            double speed = 1.5 + 2.5 * unit();
            double x = travel(unit(), direction * speed, width, 220);
            double y = height * (0.07 + 0.11 * i + 0.04 * unit()) + Math.sin(frame * 0.05 + i) * 3;
            double size = 0.8 + 0.5 * unit();
            Color color = color();
            Graphics2D p = (Graphics2D) g.create();
            p.translate(x, y);
            p.scale(direction * size, size);
            p.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            p.setColor(new Color(255, 255, 255, 170));
            p.drawLine(-60, 0, -150, 0);
            p.setColor(color.darker());
            p.fillPolygon(new int[] {-44, -52, -38, -26}, new int[] {-2, -26, -26, -4}, 4);
            p.setColor(Color.WHITE);
            p.fillRoundRect(-50, -10, 100, 20, 20, 20);
            p.setColor(color);
            p.fillRect(-42, -1, 84, 4);
            p.fillPolygon(new int[] {-4, -26, -10, 20}, new int[] {2, 30, 30, 2}, 4);
            p.setColor(new Color(0x25405e));
            for (int window = -30; window <= 22; window += 10) {
                p.fillOval(window, -7, 5, 5);
            }
            p.fillOval(36, -7, 9, 7);
            p.dispose();
        }
    }

    private void drawBuildings(Graphics2D g, int width, int height) {
        int ground = height * 66 / 100;
        int x = 0;
        while (x < width) {
            int w = 60 + below(70);
            int h = (int) (height * (0.12 + 0.24 * unit()));
            g.setColor(Color.getHSBColor((float) unit(), 0.25f, 0.8f));
            g.fillRect(x, ground - h, w - 6, h);
            g.setColor(new Color(0x33506e));
            int lit = value();
            for (int row = 0, wy = ground - h + 10; wy < ground - 28; wy += 22, row++) {
                for (int column = 0, wx = x + 8; wx + 12 < x + w - 8; wx += 20, column++) {
                    g.setColor((lit >> ((row + column * 3) % 8) & 1) == 1 ? new Color(0xfff3b0) : new Color(0x33506e));
                    g.fillRect(wx, wy, 11, 13);
                }
            }
            g.setColor(new Color(0x5a3b2a));
            g.fillRect(x + (w - 6) / 2 - 8, ground - 22, 16, 22);
            x += w;
        }
    }

    private void drawPeople(Graphics2D g, int width, int top, int bottom) {
        int people = 7 + below(4);
        for (int i = 0; i < people; i++) {
            int direction = below(2) == 0 ? 1 : -1;
            double speed = 0.5 + 1.1 * unit();
            double x = travel(unit(), direction * speed, width, 30);
            double feet = top + (bottom - top) * (0.45 + 0.5 * i / people);
            double tall = (bottom - top) * (0.55 + 0.25 * unit());
            Color shirt = color();
            Color skin = Color.getHSBColor(0.07f, (float) (0.35 + 0.4 * unit()), (float) (0.45 + 0.5 * unit()));
            int extra = below(5);
            double swing = Math.sin(frame * speed * 0.35 + i) * tall * 0.14;
            double head = tall * 0.22;
            double hip = feet - tall * 0.38;
            double neck = feet - tall + head;
            Graphics2D p = (Graphics2D) g.create();
            p.translate(x, 0);
            p.scale(direction, 1);
            p.setStroke(new BasicStroke((float) (tall * 0.09), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            p.setColor(new Color(0x2b2f3a));
            line(p, 0, hip, swing, feet);
            line(p, 0, hip, -swing, feet);
            p.setColor(shirt);
            p.setStroke(new BasicStroke((float) (tall * 0.17), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            line(p, 0, neck + tall * 0.08, 0, hip);
            p.setColor(skin);
            p.setStroke(new BasicStroke((float) (tall * 0.06), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            line(p, 0, neck + tall * 0.1, -swing * 0.8, hip);
            double handX = extra < 2 ? tall * 0.18 : swing * 0.8;
            double handY = extra < 2 ? neck + tall * 0.2 : hip;
            line(p, 0, neck + tall * 0.1, handX, handY);
            p.fill(new java.awt.geom.Ellipse2D.Double(-head / 2, neck - head, head, head));
            p.setStroke(new BasicStroke(1.2f));
            p.setColor(new Color(0x333333));
            if (extra == 0) {
                double sway = Math.sin(frame * 0.07 + i) * 4;
                line(p, handX, handY, handX + sway, neck - tall * 0.5);
                p.setColor(color());
                p.fill(new java.awt.geom.Ellipse2D.Double(handX + sway - 8, neck - tall * 0.5 - 20, 16, 20));
            } else if (extra == 1) {
                line(p, handX, handY, handX, neck - head - 6);
                p.setColor(color());
                p.fill(new java.awt.geom.Arc2D.Double(handX - tall * 0.34, neck - head - tall * 0.24,
                        tall * 0.68, tall * 0.4, 0, 180, java.awt.geom.Arc2D.CHORD));
            } else if (extra == 2) {
                double dog = tall * 0.55;
                line(p, handX, handY, dog, feet - tall * 0.2);
                p.setColor(new Color(0x8a5a30));
                p.fill(new java.awt.geom.Ellipse2D.Double(dog - 4, feet - tall * 0.24, tall * 0.3, tall * 0.14));
                p.fill(new java.awt.geom.Ellipse2D.Double(dog + tall * 0.2, feet - tall * 0.33,
                        tall * 0.14, tall * 0.13));
                p.setStroke(new BasicStroke(2.5f));
                line(p, dog, feet - tall * 0.14, dog - swing * 0.4, feet);
                line(p, dog + tall * 0.2, feet - tall * 0.14, dog + tall * 0.2 + swing * 0.4, feet);
            }
            p.dispose();
        }
    }

    private static void line(Graphics2D g, double x1, double y1, double x2, double y2) {
        g.draw(new java.awt.geom.Line2D.Double(x1, y1, x2, y2));
    }

    /** Cars in one lane share a speed and keep to their own stretch of it, so they never collide. */
    private void drawCars(Graphics2D g, int width, int wheels, int direction) {
        double speed = 2 + 3 * unit();
        int cars = 2 + below(2);
        for (int i = 0; i < cars; i++) {
            double x = travel((i + 0.35 * unit()) / cars, direction * speed, width, 140);
            int kind = below(3);
            Color color = color();
            Graphics2D c = (Graphics2D) g.create();
            c.translate(x, wheels);
            c.scale(direction, 1);
            c.setColor(color);
            if (kind == 0) {
                Path2D roof = new Path2D.Double();
                roof.moveTo(-30, -28);
                roof.lineTo(-16, -48);
                roof.lineTo(20, -48);
                roof.lineTo(36, -28);
                c.fill(roof);
                c.fillRoundRect(-55, -32, 110, 24, 16, 16);
                glass(c, -16, -44, 16, 15);
                glass(c, 5, -44, 18, 15);
            } else if (kind == 1) {
                c.fillRoundRect(-75, -64, 150, 56, 14, 14);
                for (int window = -66; window < 50; window += 24) {
                    glass(c, window, -55, 18, 20);
                }
                glass(c, 56, -55, 14, 30);
            } else {
                c.fillRect(-70, -62, 92, 54);
                c.setColor(color.darker());
                c.fillRoundRect(26, -48, 42, 40, 14, 14);
                glass(c, 46, -42, 18, 15);
            }
            c.setColor(new Color(0xfff6a0));
            c.fillOval(kind == 0 ? 49 : kind == 1 ? 68 : 61, -24, 7, 7);
            for (int wheel : new int[] {-38, 38}) {
                c.setColor(new Color(0x17181c));
                c.fillOval(wheel - 13, -20, 26, 26);
                c.setColor(new Color(0xc9ccd3));
                c.fillOval(wheel - 5, -12, 10, 10);
                c.setColor(new Color(0x17181c));
                double turn = frame * speed / 13;
                line(c, wheel, -7, wheel + 5 * Math.cos(turn), -7 + 5 * Math.sin(turn));
            }
            c.dispose();
        }
    }

    private static void glass(Graphics2D g, int x, int y, int width, int height) {
        Color body = g.getColor();
        g.setColor(new Color(0xbfe3ff));
        g.fillRoundRect(x, y, width, height, 5, 5);
        g.setColor(body);
    }

    private Color color() {
        return Color.getHSBColor((float) unit(), 0.75f, 0.85f);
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
