import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JPanel;
import javax.swing.Timer;

/** Each run of three bytes (n, n+1, n+2) as a point in a cube that can be turned. */
final class LagPlot3D extends Views.View {

    private static final int MAX_POINTS = 8000;
    /** Turns the cube so that the planes of the RANDU generator are seen edge-on. */
    private static final double RANDU_YAW = Math.atan(2.0 / 3.0);

    private final JCheckBox rotate = new JCheckBox("Rotate", true);
    private double yaw = 0.7;
    private double pitch = 0.45;
    private int dragX;
    private int dragY;

    LagPlot3D() {
        super("3D lag plot (x = byte n, y = byte n+1, z = byte n+2). Drag to turn.");
        setLayout(new BorderLayout());
        JPanel buttons = new JPanel(new FlowLayout());
        buttons.add(rotate);
        JButton edgeOn = new JButton("RANDU angle");
        edgeOn.addActionListener(e -> {
            rotate.setSelected(false);
            yaw = RANDU_YAW;
            pitch = 0;
            repaint();
        });
        buttons.add(edgeOn);
        add(buttons, BorderLayout.SOUTH);
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                dragX = e.getX();
                dragY = e.getY();
                rotate.setSelected(false);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                yaw += (e.getX() - dragX) * 0.01;
                pitch = Math.max(-1.5, Math.min(1.5, pitch + (e.getY() - dragY) * 0.01));
                dragX = e.getX();
                dragY = e.getY();
                repaint();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        new Timer(40, e -> {
            if (rotate.isSelected() && data != null && isShowing()) {
                yaw += 0.01;
                repaint();
            }
        }).start();
    }

    /** Screen x, screen y and depth of a point given in a cube running from -1 to 1. */
    private double[] project(double x, double y, double z, double scale, double middleX, double middleY) {
        double across = x * Math.cos(yaw) - y * Math.sin(yaw);
        double depth = x * Math.sin(yaw) + y * Math.cos(yaw);
        double up = z * Math.cos(pitch) - depth * Math.sin(pitch);
        double away = z * Math.sin(pitch) + depth * Math.cos(pitch);
        return new double[] {middleX + across * scale, middleY - up * scale, away};
    }

    @Override
    void draw(Graphics2D g, int width, int height) {
        int stage = height - 40;
        int points = Math.min(MAX_POINTS, data.recent.length - 2);
        if (stage < 50 || width < 50) {
            return;
        }
        double scale = Math.min(width, stage) / 3.5;
        BufferedImage image = new BufferedImage(width, stage, BufferedImage.TYPE_INT_RGB);
        Graphics2D plot = image.createGraphics();
        plot.setColor(new Color(0x0c0c18));
        plot.fillRect(0, 0, width, stage);

        plot.setColor(new Color(0x55587a));
        for (int corner = 0; corner < 8; corner++) {
            for (int axis = 0; axis < 3; axis++) {
                if ((corner >> axis & 1) == 0) {
                    double[] a = corner(corner, scale, width, stage);
                    double[] b = corner(corner | 1 << axis, scale, width, stage);
                    plot.drawLine((int) a[0], (int) a[1], (int) b[0], (int) b[1]);
                }
            }
        }

        int first = data.recent.length - 2 - points;
        for (int i = first; i < first + points; i++) {
            double[] p = project((data.recent[i] & 0xff) / 127.5 - 1, (data.recent[i + 1] & 0xff) / 127.5 - 1,
                    (data.recent[i + 2] & 0xff) / 127.5 - 1, scale, width / 2.0, stage / 2.0);
            double near = Math.max(0, Math.min(1, 0.5 - p[2] / 3.4));
            plot.setColor(new Color((int) (50 + 190 * near), (int) (90 + 165 * near), (int) (150 + 105 * near)));
            plot.fillRect((int) p[0], (int) p[1], 2, 2);
        }

        plot.setColor(new Color(0xffd766));
        String[] names = {"x", "y", "z"};
        for (int axis = 0; axis < 3; axis++) {
            double[] end = project(axis == 0 ? 1.15 : -1, axis == 1 ? 1.15 : -1, axis == 2 ? 1.15 : -1,
                    scale, width / 2.0, stage / 2.0);
            plot.drawString(names[axis], (int) end[0], (int) end[1]);
        }
        plot.drawString(String.format("%,d most recent points", Math.max(0, points)), 8, 18);
        plot.dispose();
        g.drawImage(image, 0, 0, null);
    }

    private double[] corner(int bits, double scale, int width, int height) {
        return project((bits & 1) * 2 - 1, (bits >> 1 & 1) * 2 - 1, (bits >> 2 & 1) * 2 - 1,
                scale, width / 2.0, height / 2.0);
    }
}
