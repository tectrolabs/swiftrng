import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.IntSupplier;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.Timer;

/** Picks numbers from the bytes: five different ones of 1 to 69, and a bonus number of 1 to 26. */
final class NumberDraw extends Views.View {

    static final int BYTES_NEEDED = 64;
    private static final int HISTORY = 8;
    private static final int FRAME_MS = 30;
    private static final int FLIGHT = 22;

    private final JButton again = new JButton("Draw again");
    private final List<int[]> draws = new ArrayList<>();
    private long cursor;
    private int frame;
    private final Random effects = new Random();
    private final double[][] drum = new double[36][5];
    private final List<double[]> confetti = new ArrayList<>();
    private boolean outOfBytes;
    private boolean started;
    private int count;

    NumberDraw() {
        super("Number draw: five of 1 to 69 and a bonus of 1 to 26");
        setLayout(new BorderLayout());
        JPanel buttons = new JPanel(new FlowLayout());
        buttons.add(again);
        add(buttons, BorderLayout.SOUTH);
        again.setEnabled(false);
        again.addActionListener(e -> pick());
        for (double[] ball : drum) {
            ball[0] = effects.nextDouble() - 0.5;
            ball[1] = effects.nextDouble() - 0.5;
            ball[4] = effects.nextFloat();
        }
        new Timer(FRAME_MS, e -> animate()).start();
    }

    private void animate() {
        if (!isShowing()) {
            return;
        }
        frame++;
        stirDrum();
        if (!draws.isEmpty() && frame == landing(5)) {
            burst();
        }
        for (int i = confetti.size() - 1; i >= 0; i--) {
            double[] c = confetti.get(i);
            c[0] += c[2];
            c[1] += c[3];
            c[2] *= 0.98;
            c[3] = c[3] * 0.98 + 0.00045;
            c[4] += c[5];
            if (c[1] > 1.1) {
                confetti.remove(i);
            }
        }
        repaint();
    }

    private static int launch(int ball) {
        return 12 + ball * 20;
    }

    private static int landing(int ball) {
        return launch(ball) + FLIGHT;
    }

    private boolean drawing() {
        return !draws.isEmpty() && frame < landing(5);
    }

    /** Moves the decorative balls, which live in a circle of radius 1. */
    private void stirDrum() {
        double push = drawing() ? 0.022 : 0.004;
        for (double[] b : drum) {
            b[2] += (effects.nextDouble() - 0.5) * push - b[1] * push * 0.5;
            b[3] += (effects.nextDouble() - 0.5) * push + b[0] * push * 0.5 + 0.004;
            b[2] *= 0.96;
            b[3] *= 0.96;
            b[0] += b[2];
            b[1] += b[3];
            double distance = Math.hypot(b[0], b[1]);
            if (distance > 0.88) {
                double nx = b[0] / distance;
                double ny = b[1] / distance;
                double out = b[2] * nx + b[3] * ny;
                if (out > 0) {
                    b[2] -= 1.8 * out * nx;
                    b[3] -= 1.8 * out * ny;
                }
                b[0] = nx * 0.88;
                b[1] = ny * 0.88;
            }
        }
    }

    /** Positions are fractions of the drawing area so that resizing keeps them in place. */
    private void burst() {
        for (int i = 0; i < 220; i++) {
            double angle = 2 * Math.PI * effects.nextDouble();
            double speed = 0.004 + 0.02 * effects.nextDouble();
            confetti.add(new double[] {0.5, 0.2, speed * Math.cos(angle), speed * Math.sin(angle) - 0.008,
                    angle, effects.nextDouble() - 0.5, effects.nextDouble()});
        }
    }

    void reset() {
        data = null;
        cursor = 0;
        draws.clear();
        count = 0;
        confetti.clear();
        frame = 0;
        outOfBytes = false;
        started = false;
        again.setEnabled(false);
        repaint();
    }

    void offer(Stats.Snapshot snapshot, boolean finished) {
        data = snapshot;
        if (!started && (finished || snapshot.bytes >= BYTES_NEEDED)) {
            started = true;
            again.setEnabled(true);
            pick();
        }
    }

    private void pick() {
        int[] numbers = draw(this::nextByte);
        outOfBytes = numbers == null;
        if (numbers != null) {
            draws.add(0, numbers);
            count++;
            if (draws.size() > HISTORY) {
                draws.remove(HISTORY);
            }
            confetti.clear();
            frame = 0;
        }
        repaint();
    }

    private int nextByte() {
        long start = data.bytes - data.recent.length;
        cursor = Math.max(cursor, start);
        return cursor >= data.bytes ? -1 : data.recent[(int) (cursor++ - start)] & 0xff;
    }

    /** Returns five sorted white balls followed by the bonus ball, or null if the bytes run out. */
    static int[] draw(IntSupplier bytes) {
        int[] numbers = new int[6];
        boolean[] taken = new boolean[70];
        for (int i = 0; i < 5; ) {
            int value = below(69, bytes);
            if (value < 0) {
                return null;
            }
            if (!taken[value + 1]) {
                taken[value + 1] = true;
                numbers[i++] = value + 1;
            }
        }
        int special = below(26, bytes);
        if (special < 0) {
            return null;
        }
        numbers[5] = special + 1;
        Arrays.sort(numbers, 0, 5);
        return numbers;
    }

    private static int below(int n, IntSupplier bytes) {
        while (true) {
            int value = bytes.getAsInt();
            if (value < 0) {
                return -1;
            }
            if (value < 256 - 256 % n) {
                return value % n;
            }
        }
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        if (draws.isEmpty()) {
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int stage = height - 66;
        g.clipRect(0, 0, width, stage);
        g.setPaint(new GradientPaint(0, 0, new Color(0x1b1145), 0, stage, new Color(0x05040f)));
        g.fillRect(0, 0, width, stage);
        drawBeams(g, width, stage);

        int size = Math.max(20, Math.min(width / 7, stage / 5));
        int left = (width - size * 6) / 2;
        int top = stage / 9;
        int drumRadius = Math.max(30, Math.min(width / 4, stage / 5));
        int drumX = width / 2;
        int drumY = top + size + drumRadius + 24;
        drawDrum(g, drumX, drumY, drumRadius);

        g.setFont(getFont().deriveFont(Font.BOLD, 26f));
        g.setColor(Color.getHSBColor(frame / 90f, 0.35f, 1f));
        centered(g, drawing() ? "Drawing\u2026" : "Your numbers", width, top - 16);

        int[] numbers = draws.get(0);
        double diameter = size - 10;
        for (int i = 0; i < 6; i++) {
            double slotX = left + i * size + size / 2.0;
            double slotY = top + size / 2.0;
            g.setColor(new Color(255, 255, 255, 40));
            g.draw(new Ellipse2D.Double(slotX - diameter / 2, slotY - diameter / 2, diameter, diameter));
            int since = frame - launch(i);
            if (since < 0) {
                continue;
            }
            if (since < FLIGHT) {
                double t = since / (double) FLIGHT;
                double eased = t * t * (3 - 2 * t);
                double x = drumX + (slotX - drumX) * eased;
                double y = drumY - drumRadius + (slotY - drumY + drumRadius) * eased - Math.sin(Math.PI * t) * size * 0.7;
                for (int trail = 1; trail <= 5; trail++) {
                    double back = Math.max(0, t - 0.04 * trail);
                    double e = back * back * (3 - 2 * back);
                    double r = diameter * (0.5 - 0.06 * trail) * (0.4 + 0.6 * back);
                    g.setColor(new Color(255, 220, 120, 90 - 15 * trail));
                    g.fill(new Ellipse2D.Double(drumX + (slotX - drumX) * e - r / 2,
                            drumY - drumRadius + (slotY - drumY + drumRadius) * e
                                    - Math.sin(Math.PI * back) * size * 0.7 - r / 2, r, r));
                }
                ball(g, numbers[i], i == 5, x, y, diameter * (0.4 + 0.6 * t), diameter * (0.4 + 0.6 * t));
            } else {
                int after = since - FLIGHT;
                double wobble = Math.exp(-after / 5.0) * Math.cos(after * 0.9) * 0.22;
                double lift = drawing() ? 0 : Math.sin(frame * 0.09 - i * 0.7) * 4;
                glow(g, slotX, slotY + lift, diameter * (0.72 + (i == 5 ? 0.1 * Math.sin(frame * 0.15) : 0)),
                        i == 5 ? new Color(0xff3355) : new Color(0x8fb8ff));
                ball(g, numbers[i], i == 5, slotX, slotY + lift, diameter * (1 + wobble), diameter * (1 - wobble));
                if (after < 14) {
                    double r = diameter * (0.5 + after * 0.05);
                    g.setStroke(new BasicStroke(3f));
                    g.setColor(new Color(255, 255, 255, 200 - 14 * after));
                    g.draw(new Ellipse2D.Double(slotX - r, slotY - r, 2 * r, 2 * r));
                    g.setStroke(new BasicStroke(1f));
                }
            }
        }

        int y = drumY + drumRadius + 30;
        g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        g.setColor(new Color(0xc9c4ee));
        if (outOfBytes) {
            centered(g, "Out of bytes. Press Start to read more.", width, y);
            y += 20;
        }
        for (int i = 1; i < draws.size() && y < stage - 36; i++, y += 19) {
            int[] n = draws.get(i);
            centered(g, String.format("#%-3d %2d %2d %2d %2d %2d  + %2d", count - i,
                    n[0], n[1], n[2], n[3], n[4], n[5]), width, y);
        }

        for (double[] c : confetti) {
            Graphics2D piece = (Graphics2D) g.create();
            piece.translate(c[0] * width, c[1] * stage);
            piece.rotate(c[4]);
            piece.setColor(Color.getHSBColor((float) c[6], 0.8f, 1f));
            piece.fillRect(-5, -3, 10, (int) (2 + 4 * Math.abs(Math.sin(c[4] * 2))));
            piece.dispose();
        }
        drawLights(g, width, stage);

        g.setClip(null);
        g.setFont(getFont());
        g.setColor(getForeground());
        centered(g, "For fun only: random picks do not change the odds. Not affiliated with any lottery.",
                width, height - 46);
    }

    private void drawBeams(Graphics2D g, int width, int height) {
        for (int side = 0; side < 2; side++) {
            int from = side == 0 ? 0 : width;
            double swing = Math.sin(frame * (drawing() ? 0.07 : 0.02) + side * 2) * width * 0.25;
            double aim = width / 2.0 + swing;
            Path2D beam = new Path2D.Double();
            beam.moveTo(from, 0);
            beam.lineTo(aim - width * 0.12, height);
            beam.lineTo(aim + width * 0.12, height);
            beam.closePath();
            g.setPaint(new GradientPaint(from, 0, new Color(160, 140, 255, 90),
                    (float) aim, height, new Color(160, 140, 255, 0)));
            g.fill(beam);
        }
    }

    private void drawDrum(Graphics2D g, int x, int y, int radius) {
        glow(g, x, y, radius * 1.25, new Color(0x6a5cff));
        g.setColor(new Color(255, 255, 255, 22));
        g.fillOval(x - radius, y - radius, 2 * radius, 2 * radius);
        double small = radius * 0.17;
        for (double[] b : drum) {
            shine(g, x + b[0] * radius, y + b[1] * radius, small, small,
                    Color.getHSBColor((float) b[4], 0.25f, 1f));
        }
        g.setStroke(new BasicStroke(4f));
        g.setColor(new Color(0xd9b45b));
        g.drawOval(x - radius, y - radius, 2 * radius, 2 * radius);
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(255, 255, 255, 110));
        g.drawArc(x - radius + 9, y - radius + 9, 2 * radius - 18, 2 * radius - 18, 100, 60);
        g.setStroke(new BasicStroke(1f));
    }

    private void drawLights(Graphics2D g, int width, int height) {
        int step = 24;
        int around = 2 * (width + height);
        int chase = frame / (drawing() ? 3 : 8);
        for (int i = 0; i * step < around - step / 2; i++) {
            int d = i * step;
            int x = d < width ? d : d < width + height ? width : d < 2 * width + height ? 2 * width + height - d : 0;
            int y = d < width ? 0 : d < width + height ? d - width : d < 2 * width + height ? height : around - d;
            boolean lit = (i + chase) % 3 == 0;
            x = Math.max(6, Math.min(width - 6, x));
            y = Math.max(6, Math.min(height - 6, y));
            if (lit) {
                glow(g, x, y, 10, new Color(0xffd766));
            }
            g.setColor(lit ? new Color(0xfff2b0) : new Color(0x6b5a2a));
            g.fillOval(x - 4, y - 4, 8, 8);
        }
    }

    private static void centered(Graphics2D g, String text, int width, int y) {
        g.drawString(text, (width - g.getFontMetrics().stringWidth(text)) / 2, y);
    }

    private static void glow(Graphics2D g, double x, double y, double radius, Color color) {
        g.setPaint(new RadialGradientPaint((float) x, (float) y, (float) radius, new float[] {0f, 1f},
                new Color[] {new Color(color.getRed(), color.getGreen(), color.getBlue(), 150),
                        new Color(color.getRed(), color.getGreen(), color.getBlue(), 0)}));
        g.fill(new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius));
    }

    private static void shine(Graphics2D g, double x, double y, double w, double h, Color color) {
        g.setPaint(new RadialGradientPaint((float) (x - w * 0.18), (float) (y - h * 0.2), (float) (w * 0.75),
                new float[] {0f, 0.45f, 1f}, new Color[] {Color.WHITE, color, color.darker().darker()}));
        g.fill(new Ellipse2D.Double(x - w / 2, y - h / 2, w, h));
    }

    private void ball(Graphics2D g, int number, boolean special, double x, double y, double w, double h) {
        shine(g, x, y, w, h, special ? new Color(0xe0183c) : new Color(0xe8e8f0));
        g.setColor(new Color(255, 255, 255, 235));
        g.fill(new Ellipse2D.Double(x - w * 0.31, y - h * 0.31, w * 0.62, h * 0.62));
        g.setFont(getFont().deriveFont(Font.BOLD, (float) (w * 0.34)));
        FontMetrics fm = g.getFontMetrics();
        String text = Integer.toString(number);
        g.setColor(special ? new Color(0xb00020) : new Color(0x14142a));
        g.drawString(text, (float) (x - fm.stringWidth(text) / 2.0),
                (float) (y + (fm.getAscent() - fm.getDescent()) / 2.0));
    }
}
