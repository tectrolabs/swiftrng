import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.Timer;

/** Two bugs race through a maze for dots and gems. The maze and every turn come from the bytes. */
final class MazeWalker extends Views.View {

    static final int COLS = 17;
    static final int ROWS = 13;
    private static final int CELLS = COLS * ROWS;
    private static final int BYTES_TO_BEGIN = 1000;
    private static final int GEMS = 5;
    private static final int GEM_POINTS = 10;
    private static final int TRAIL = 14;
    private static final int BANNER_TICKS = 90;
    private static final int[] DX = {1, 0, -1, 0};
    private static final int[] DY = {0, 1, 0, -1};
    private static final Color[] WALL_COLORS = {new Color(0xb060e0), new Color(0x3fa7ff), new Color(0xff5c8a),
            new Color(0x2fd3c4), new Color(0xff9d3f)};

    static final class Bug {
        final String name;
        final Color color;
        final Deque<Integer> trail = new ArrayDeque<>();
        int cell;
        int next = -1;
        int heading;
        double progress;
        int score;
        int wins;
        int steps;

        Bug(String name, Color color) {
            this.name = name;
            this.color = color;
        }
    }

    private static final class Spark {
        double x;
        double y;
        final double dx;
        final double dy;
        final Color color;
        int life = 18;

        Spark(double x, double y, double angle, Color color) {
            this.x = x;
            this.y = y;
            this.dx = 0.07 * Math.cos(angle);
            this.dy = 0.07 * Math.sin(angle);
            this.color = color;
        }
    }

    final int[] open = new int[CELLS];
    final int[] portals = {-1, -1};
    final Bug[] bugs = {new Bug("Mint", new Color(0x3ddc84)), new Bug("Coral", new Color(0xff7a59))};
    private final boolean[] dot = new boolean[CELLS];
    private final boolean[] gem = new boolean[CELLS];
    private final List<Spark> sparks = new ArrayList<>();
    private final JButton pauseButton = new JButton("Pause");
    private long cursor;
    private boolean built;
    private boolean paused;
    private boolean outOfBytes;
    private int dotsLeft;
    int level;
    private int banner;
    private int frame;
    private String result = "";

    MazeWalker() {
        super("Maze walker: two bugs steered by the bytes");
        setLayout(new BorderLayout());
        JPanel buttons = new JPanel(new FlowLayout());
        buttons.add(pauseButton);
        add(buttons, BorderLayout.SOUTH);
        pauseButton.addActionListener(e -> setPaused(!paused));
        new Timer(30, e -> tick()).start();
    }

    void reset() {
        data = null;
        cursor = 0;
        built = false;
        outOfBytes = false;
        level = 0;
        banner = 0;
        sparks.clear();
        for (Bug bug : bugs) {
            bug.wins = 0;
            bug.steps = 0;
        }
        setPaused(false);
        repaint();
    }

    void pause() {
        setPaused(true);
    }

    private void setPaused(boolean value) {
        paused = value;
        pauseButton.setText(paused ? "Resume" : "Pause");
        repaint();
    }

    private void tick() {
        if (paused || data == null || !isShowing()) {
            return;
        }
        frame++;
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            s.x += s.dx;
            s.y += s.dy;
            if (--s.life <= 0) {
                sparks.remove(i);
            }
        }
        if (!built) {
            if (data.bytes >= BYTES_TO_BEGIN) {
                build();
            }
        } else if (banner > 0) {
            if (--banner == 0) {
                built = false;
            }
        } else {
            for (Bug bug : bugs) {
                advance(bug);
                if (banner > 0) {
                    break;
                }
            }
        }
        repaint();
    }

    private void advance(Bug bug) {
        if (bug.next < 0) {
            choose(bug);
        } else {
            bug.progress += 0.2;
            if (bug.progress >= 1) {
                arrive(bug);
            }
        }
    }

    private int nextByte() {
        long start = data.bytes - data.recent.length;
        cursor = Math.max(cursor, start);
        if (cursor >= data.bytes) {
            return -1;
        }
        return data.recent[(int) (cursor++ - start)] & 0xff;
    }

    /** Returns 0 to n-1 with equal probability for uniform bytes, or -1 when no bytes are left. */
    private int randomBelow(int n) {
        while (true) {
            int value = nextByte();
            if (value < 0) {
                outOfBytes = true;
                return -1;
            }
            outOfBytes = false;
            if (value < 256 - 256 % n) {
                return value % n;
            }
        }
    }

    private static int neighbor(int from, int direction) {
        int x = from % COLS + DX[direction];
        int y = from / COLS + DY[direction];
        return x < 0 || x >= COLS || y < 0 || y >= ROWS ? -1 : y * COLS + x;
    }

    private void connect(int from, int direction) {
        open[from] |= 1 << direction;
        open[neighbor(from, direction)] |= 1 << (direction + 2) % 4;
    }

    private void build() {
        Arrays.fill(open, 0);
        boolean[] visited = new boolean[CELLS];
        int[] stack = new int[CELLS];
        int depth = 1;
        visited[0] = true;
        int[] choices = new int[4];
        while (depth > 0) {
            int current = stack[depth - 1];
            int count = 0;
            for (int d = 0; d < 4; d++) {
                int n = neighbor(current, d);
                if (n >= 0 && !visited[n]) {
                    choices[count++] = d;
                }
            }
            if (count == 0) {
                depth--;
                continue;
            }
            int picked = randomBelow(count);
            if (picked < 0) {
                return;
            }
            connect(current, choices[picked]);
            int n = neighbor(current, choices[picked]);
            visited[n] = true;
            stack[depth++] = n;
        }
        for (int i = 0; i < CELLS; i++) {
            for (int d = 0; d < 2; d++) {
                if (neighbor(i, d) >= 0 && randomBelow(8) == 0) {
                    connect(i, d);
                }
            }
        }

        bugs[0].cell = 0;
        bugs[1].cell = CELLS - 1;
        boolean[] used = new boolean[CELLS];
        used[0] = true;
        used[CELLS - 1] = true;
        Arrays.fill(gem, false);
        for (int i = 0; i < portals.length + GEMS; i++) {
            int at;
            do {
                at = randomBelow(CELLS);
                if (at < 0) {
                    return;
                }
            } while (used[at]);
            used[at] = true;
            if (i < portals.length) {
                portals[i] = at;
            } else {
                gem[at] = true;
            }
        }
        dotsLeft = 0;
        for (int i = 0; i < CELLS; i++) {
            dot[i] = !used[i] || gem[i];
            dotsLeft += dot[i] ? 1 : 0;
        }
        for (Bug bug : bugs) {
            bug.next = -1;
            bug.score = 0;
            bug.trail.clear();
        }
        level++;
        built = true;
    }

    /** Picks an open direction, turning back only at a dead end. */
    private void choose(Bug bug) {
        int back = (bug.heading + 2) % 4;
        int[] choices = new int[4];
        int count = 0;
        for (int d = 0; d < 4; d++) {
            if ((open[bug.cell] & 1 << d) != 0 && d != back) {
                choices[count++] = d;
            }
        }
        if (count == 0) {
            for (int d = 0; d < 4; d++) {
                if ((open[bug.cell] & 1 << d) != 0) {
                    choices[count++] = d;
                }
            }
        }
        int picked = randomBelow(count);
        if (picked < 0) {
            return;
        }
        bug.heading = choices[picked];
        bug.next = neighbor(bug.cell, bug.heading);
        bug.progress = 0;
    }

    private void arrive(Bug bug) {
        bug.trail.addFirst(bug.cell);
        if (bug.trail.size() > TRAIL) {
            bug.trail.removeLast();
        }
        bug.cell = bug.next;
        bug.next = -1;
        bug.steps++;
        for (int i = 0; i < portals.length; i++) {
            if (bug.cell == portals[i]) {
                burst(bug.cell, Color.CYAN, 10);
                bug.cell = portals[1 - i];
                bug.trail.clear();
                burst(bug.cell, Color.CYAN, 10);
                break;
            }
        }
        if (!dot[bug.cell]) {
            return;
        }
        dot[bug.cell] = false;
        bug.score += gem[bug.cell] ? GEM_POINTS : 1;
        if (gem[bug.cell]) {
            gem[bug.cell] = false;
            burst(bug.cell, new Color(0xffe066), 16);
        }
        if (--dotsLeft == 0) {
            finish();
        }
    }

    private void finish() {
        int difference = bugs[0].score - bugs[1].score;
        if (difference == 0) {
            result = "A tie!";
        } else {
            Bug winner = bugs[difference > 0 ? 0 : 1];
            winner.wins++;
            result = winner.name + " wins maze " + level + "!";
        }
        banner = BANNER_TICKS;
    }

    private void burst(int cell, Color color, int count) {
        for (int i = 0; i < count; i++) {
            sparks.add(new Spark(cell % COLS + 0.5, cell / COLS + 0.5, 2 * Math.PI * i / count, color));
        }
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        FontMetrics fm = g.getFontMetrics();
        g.setColor(getForeground());
        if (!built) {
            g.drawString(outOfBytes ? "Out of bytes. Press Start to read more."
                    : "Waiting for " + BYTES_TO_BEGIN + " bytes to build a maze.", 0, fm.getAscent());
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int x = 0;
        g.setFont(g.getFont().deriveFont(Font.BOLD, 15f));
        for (Bug bug : bugs) {
            String text = bug.name + " " + bug.score + " (won " + bug.wins + ")";
            g.setColor(bug.color.darker());
            g.fillOval(x, 3, 12, 12);
            g.setColor(getForeground());
            g.drawString(text, x + 18, 15);
            x += g.getFontMetrics().stringWidth(text) + 44;
        }
        g.drawString("Maze " + level + (outOfBytes ? "  (out of bytes)" : ""), x, 15);

        int top = 26;
        int room = height - top - 40;
        int size = Math.max(4, Math.min(width / COLS, room / ROWS));
        g.translate((width - size * COLS) / 2, top + (room - size * ROWS) / 2);
        g.setColor(new Color(0x0d0d1f));
        g.fillRoundRect(-4, -4, size * COLS + 8, size * ROWS + 8, 12, 12);
        drawTrails(g, size);
        drawWalls(g, size);
        drawItems(g, size);
        for (Bug bug : bugs) {
            drawBug(g, bug, size);
        }
        for (Spark s : sparks) {
            g.setColor(new Color(s.color.getRed(), s.color.getGreen(), s.color.getBlue(), s.life * 14));
            g.fillOval((int) (s.x * size) - 3, (int) (s.y * size) - 3, 6, 6);
        }
        if (banner > 0) {
            g.setColor(new Color(0, 0, 0, 200));
            g.fillRect(0, size * ROWS / 2 - 34, size * COLS, 68);
            g.setFont(g.getFont().deriveFont(Font.BOLD, 32f));
            g.setColor(Color.getHSBColor(frame / 40f, 0.5f, 1f));
            g.drawString(result, (size * COLS - g.getFontMetrics().stringWidth(result)) / 2, size * ROWS / 2 + 11);
        }
    }

    private void drawTrails(Graphics2D g, int size) {
        for (Bug bug : bugs) {
            int age = 0;
            for (int at : bug.trail) {
                int alpha = 90 * (TRAIL - age++) / TRAIL;
                g.setColor(new Color(bug.color.getRed(), bug.color.getGreen(), bug.color.getBlue(), alpha));
                g.fillRoundRect(at % COLS * size + 3, at / COLS * size + 3, size - 6, size - 6, size / 3, size / 3);
            }
        }
    }

    private void drawWalls(Graphics2D g, int size) {
        Path2D walls = new Path2D.Double();
        walls.append(new java.awt.Rectangle(0, 0, size * COLS, size * ROWS), false);
        for (int i = 0; i < CELLS; i++) {
            int x = i % COLS * size;
            int y = i / COLS * size;
            if ((open[i] & 1) == 0 && i % COLS < COLS - 1) {
                walls.moveTo(x + size, y);
                walls.lineTo(x + size, y + size);
            }
            if ((open[i] & 2) == 0 && i / COLS < ROWS - 1) {
                walls.moveTo(x, y + size);
                walls.lineTo(x + size, y + size);
            }
        }
        Color color = WALL_COLORS[(level - 1) % WALL_COLORS.length];
        float width = Math.max(2, size / 10f);
        g.setStroke(new BasicStroke(width * 3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 50));
        g.draw(walls);
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(color);
        g.draw(walls);
    }

    private void drawItems(Graphics2D g, int size) {
        for (int i = 0; i < CELLS; i++) {
            int cx = i % COLS * size + size / 2;
            int cy = i / COLS * size + size / 2;
            if (gem[i]) {
                float r = (float) (size * (0.42 + 0.06 * Math.sin(frame * 0.15 + i)));
                g.setPaint(new RadialGradientPaint(cx, cy, r, new float[] {0f, 1f},
                        new Color[] {new Color(255, 224, 102, 170), new Color(255, 224, 102, 0)}));
                g.fillOval((int) (cx - r), (int) (cy - r), (int) (2 * r), (int) (2 * r));
                int h = size / 4;
                g.setColor(new Color(0xffe066));
                g.fillPolygon(new int[] {cx, cx + h, cx, cx - h}, new int[] {cy - h, cy, cy + h, cy}, 4);
            } else if (dot[i]) {
                int r = Math.max(2, size / 12);
                g.setColor(new Color(0xffd9a0));
                g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
            }
        }
        for (int at : portals) {
            int cx = at % COLS * size + size / 2;
            int cy = at / COLS * size + size / 2;
            g.setStroke(new BasicStroke(Math.max(2, size / 14f)));
            for (int ring = 0; ring < 3; ring++) {
                int r = size * (ring + 1) / 8;
                g.setColor(new Color(80, 230, 255, 255 - 60 * ring));
                g.drawArc(cx - r, cy - r, 2 * r, 2 * r, frame * (8 - 2 * ring) % 360 + ring * 90, 250);
            }
        }
    }

    private void drawBug(Graphics2D g, Bug bug, int size) {
        double along = bug.next < 0 ? 0 : Math.min(1, bug.progress);
        int x = (int) ((bug.cell % COLS + 0.5 + DX[bug.heading] * along) * size);
        int y = (int) ((bug.cell / COLS + 0.5 + DY[bug.heading] * along) * size);
        int body = size * 3 / 5;
        int half = body / 2;
        g.setStroke(new BasicStroke(Math.max(2, size / 14f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(bug.color);
        g.drawLine(x - half / 2, y - half, x - half, y - half - size / 6);
        g.drawLine(x + half / 2, y - half, x + half, y - half - size / 6);
        int step = bug.progress % 0.4 < 0.2 ? size / 12 : 0;
        g.fillOval(x - half, y + half - size / 8 + step, size / 5, size / 6);
        g.fillOval(x + half - size / 5, y + half - size / 8 + (size / 12 - step), size / 5, size / 6);
        g.fillRoundRect(x - half, y - half, body, body, body / 2, body / 2);
        int eye = Math.max(3, body / 3);
        for (int side = -1; side <= 1; side += 2) {
            int ex = x + side * body / 5;
            int ey = y - body / 8;
            g.setColor(Color.WHITE);
            g.fillOval(ex - eye / 2, ey - eye / 2, eye, eye);
            g.setColor(Color.BLACK);
            g.fillOval(ex - eye / 4 + DX[bug.heading] * eye / 5, ey - eye / 4 + DY[bug.heading] * eye / 5,
                    eye / 2, eye / 2);
        }
    }
}
