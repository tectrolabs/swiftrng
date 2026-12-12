import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

public final class RngVisualizer {

    private static final double DEFAULT_MB = 4.0;
    private static final double SP80022_MB = 16.0;

    private static final String[] SOURCES = {"SwiftRNG device", "Binary file", "java.util.Random",
            "Biased bits", "Sticky bits", "RANDU (flawed)"};
    private static final String[] SOURCE_KEYS = {"swrng", "file", "random", "biased", "sticky", "randu"};
    private static final String[] MODES = {"default  depends on model", "sha256  SHA-256",
            "sha512  SHA-512", "xorshift64  XOR-shift mixing", "nopp  no post-processing", "noise0  raw, noise source 0",
            "noise1  raw, noise source 1"};

    private final JFrame frame = new JFrame("SwiftRNG visualizer");
    private final JComboBox<String> source = new JComboBox<>(SOURCES);
    private final JComboBox<String> mode = new JComboBox<>(MODES);
    private final JSpinner device = new JSpinner(new SpinnerNumberModel(0, 0, 24, 1));
    private final JSpinner megabytes = new JSpinner(new SpinnerNumberModel(DEFAULT_MB, 0.001, 1000.0, 1.0));
    private final JSpinner probability = new JSpinner(new SpinnerNumberModel(0.52, 0.0, 1.0, 0.01));
    private final JTextField swrngPath = new JTextField(28);
    private final JTextField filePath = new JTextField(28);
    private final JButton browse = new JButton("Browse…");
    private final JButton start = new JButton("Start");
    private final JButton stop = new JButton("Stop");
    private final JLabel status = new JLabel("Choose a source and press Start.");
    private final JLabel deviceInfo = new JLabel();
    private final Views.View[] views = {new Views.Bitmap(), new Views.Histogram(),
            new Views.Scatter(), new Views.Readout()};
    private final Kaleidoscope kaleidoscope = new Kaleidoscope();
    private final MazeWalker maze = new MazeWalker();
    private final NumberDraw numberDraw = new NumberDraw();
    private final City city = new City();
    private final NightSky sky = new NightSky();
    private final JTabbedPane tabs = new JTabbedPane();
    private final JTabbedPane demos = new JTabbedPane();
    private final Views.View lag = new LagPlot3D();
    private final Views.View runLengths = new RunLengths();
    private final Views.View spectrumView = new SpectrumView();
    private final Views.View autocorrelation = new Autocorrelation();
    private final Views.View randomWalk = new RandomWalk();
    private final Sp80022Panel sp80022 = new Sp80022Panel();

    private volatile Reader reader;
    private String snapshotFile;
    private boolean limitChosen;
    private boolean settingLimit;

    private final class Reader extends Thread {
        final Stats stats = new Stats();
        final ByteSource bytes;
        final long limit;
        final Sp80022Panel.Session nist;
        volatile boolean stopped;
        volatile String outcome;

        Reader(ByteSource bytes, long limit) {
            super("byte-reader");
            setDaemon(true);
            this.bytes = bytes;
            this.limit = limit;
            this.nist = sp80022.reset(limit);
        }

        @Override
        public void run() {
            byte[] buffer = new byte[16384];
            long total = 0;
            String result;
            try {
                while (!stopped && total < limit) {
                    int n = bytes.read(buffer, (int) Math.min(buffer.length, limit - total));
                    if (n < 0) {
                        break;
                    }
                    stats.add(buffer, n);
                    nist.add(buffer, n);
                    total += n;
                }
                result = stopped ? "Stopped." : total == 0 ? "No data received." : "Done.";
            } catch (IOException e) {
                result = stopped ? "Stopped." : e.getMessage();
            } finally {
                bytes.close();
                nist.end();
            }
            outcome = result;
        }

        void cancel() {
            stopped = true;
            bytes.close();
            interrupt();
            outcome = "Stopped.";
        }
    }

    private RngVisualizer() {
        swrngPath.setText(defaultSwrng().getPath());
        probability.setEditor(new JSpinner.NumberEditor(probability, "0.00#"));

        JPanel first = new JPanel(new FlowLayout(FlowLayout.LEFT));
        first.add(new JLabel("Source"));
        first.add(source);
        first.add(new JLabel("Limit (MB)"));
        first.add(megabytes);
        first.add(start);
        first.add(stop);
        first.add(deviceInfo);

        JPanel second = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JLabel swrngLabel = new JLabel("swrng");
        JLabel modeLabel = new JLabel("Mode");
        JLabel deviceLabel = new JLabel("Device #");
        JLabel fileLabel = new JLabel("File");
        JLabel probabilityLabel = new JLabel();
        JComponent[] deviceControls = {swrngLabel, swrngPath, modeLabel, mode, deviceLabel, device};
        JComponent[] fileControls = {fileLabel, filePath, browse};
        JComponent[] bitControls = {probabilityLabel, probability};
        JLabel nothing = new JLabel("No settings for this source.");
        for (JComponent[] group : new JComponent[][] {deviceControls, fileControls, bitControls, {nothing}}) {
            for (JComponent c : group) {
                second.add(c);
            }
        }

        Runnable showControls = () -> {
            int selected = source.getSelectedIndex();
            for (JComponent c : deviceControls) {
                c.setVisible(selected == 0);
            }
            for (JComponent c : fileControls) {
                c.setVisible(selected == 1);
            }
            for (JComponent c : bitControls) {
                c.setVisible(selected == 3 || selected == 4);
            }
            nothing.setVisible(selected == 2 || selected == 5);
            deviceInfo.setVisible(selected == 0);
            probabilityLabel.setText(selected == 4 ? "P(bit repeats previous)" : "P(bit = 1)");
            second.revalidate();
            second.repaint();
        };
        source.addActionListener(e -> showControls.run());
        showControls.run();

        JPanel controls = new JPanel(new GridLayout(2, 1));
        controls.add(first);
        controls.add(second);

        JPanel grid = new JPanel(new GridLayout(2, 2, 4, 4));
        for (Views.View view : views) {
            grid.add(view);
        }

        JPanel footer = new JPanel(new GridLayout(2, 1));
        footer.add(status);
        footer.add(new JLabel("Visual checks are only a sanity test. They do not prove randomness."));
        footer.setBorder(javax.swing.BorderFactory.createEmptyBorder(2, 8, 4, 8));

        frame.add(controls, BorderLayout.NORTH);
        tabs.addTab("Analysis", grid);
        tabs.addTab("3D lag plot", lag);
        tabs.addTab("Run lengths", runLengths);
        tabs.addTab("Spectrum", spectrumView);
        tabs.addTab("Autocorrelation", autocorrelation);
        tabs.addTab("Random walk", randomWalk);
        demos.addTab("Kaleidoscope", kaleidoscope);
        demos.addTab("Maze walker", maze);
        demos.addTab("Number draw", numberDraw);
        demos.addTab("City", city);
        demos.addTab("Night sky", sky);
        tabs.addTab("SP 800-22", sp80022);
        tabs.addTab("Demos", demos);
        frame.add(tabs, BorderLayout.CENTER);
        megabytes.addChangeListener(e -> limitChosen |= !settingLimit);
        tabs.addChangeListener(e -> {
            try {
                megabytes.commitEdit();
            } catch (java.text.ParseException ignored) {
            }
            if (!limitChosen) {
                settingLimit = true;
                megabytes.setValue(tabs.getSelectedComponent() == sp80022 ? SP80022_MB : DEFAULT_MB);
                settingLimit = false;
            }
        });
        frame.add(footer, BorderLayout.SOUTH);
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);

        browse.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser(new File("."));
            if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
                filePath.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        start.addActionListener(e -> start());
        stop.addActionListener(e -> {
            if (reader != null) {
                reader.cancel();
                maze.pause();
            } else {
                sp80022.stopTests();
            }
        });
        stop.setEnabled(false);
        device.addChangeListener(e -> {
            forgetDevice();
            showDevice();
        });
        source.addActionListener(e -> showDevice());
        swrngPath.addActionListener(e -> showDevice());
        swrngPath.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                forgetDevice();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                forgetDevice();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                forgetDevice();
            }
        });
        new Timer(150, e -> refresh()).start();
    }

    private void forgetDevice() {
        if (reader == null) {
            deviceInfo.setText("");
        }
    }

    private void showDevice() {
        if (reader != null || source.getSelectedIndex() != 0) {
            return;
        }
        File executable = new File(swrngPath.getText());
        int number = (Integer) device.getValue();
        Thread query = new Thread(() -> {
            String found = ByteSource.describe(executable, number, () -> reader == null);
            SwingUtilities.invokeLater(() -> {
                if (reader == null && number == (Integer) device.getValue()) {
                    deviceInfo.setText(found == null ? "" : found);
                }
            });
        }, "device-info");
        query.setDaemon(true);
        query.start();
    }

    private static File defaultSwrng() {
        File linuxAndMac;
        try {
            File location = new File(RngVisualizer.class.getProtectionDomain().getCodeSource()
                    .getLocation().toURI());
            linuxAndMac = location.getParentFile().getParentFile().getParentFile();
        } catch (Exception e) {
            linuxAndMac = new File("..");
        }
        for (String built : new String[] {"swrng/swrng", "swrng/build/swrng"}) {
            File candidate = new File(linuxAndMac, built);
            if (candidate.canExecute()) {
                return candidate;
            }
        }
        return new File("/usr/local/bin/swrng");
    }

    private void start() {
        if (reader != null) {
            reader.cancel();
        }
        long limit = Math.max(1, Math.round(((Number) megabytes.getValue()).doubleValue() * 1_000_000));
        double p = ((Number) probability.getValue()).doubleValue();
        try {
            ByteSource bytes;
            switch (source.getSelectedIndex()) {
                case 0:
                    String flag = ((String) mode.getSelectedItem()).split(" ")[0];
                    bytes = ByteSource.describedSwiftrng(new File(swrngPath.getText()), flag,
                            (Integer) device.getValue(), limit,
                            text -> SwingUtilities.invokeLater(() -> deviceInfo.setText(text)));
                    break;
                case 1:
                    bytes = ByteSource.file(new File(filePath.getText()));
                    break;
                case 2:
                    bytes = ByteSource.javaRandom();
                    break;
                case 3:
                    bytes = ByteSource.biased(p);
                    break;
                case 4:
                    bytes = ByteSource.sticky(p);
                    break;
                default:
                    bytes = ByteSource.randu();
                    break;
            }
            deviceInfo.setText("");
            maze.reset();
            numberDraw.reset();
            city.reset();
            sky.reset();
            kaleidoscope.reset();
            reader = new Reader(bytes, limit);
            reader.start();
            stop.setEnabled(true);
            status.setText("Reading...");
        } catch (IOException e) {
            reader = null;
            stop.setEnabled(false);
            status.setText(e.getMessage());
            if (snapshotFile != null) {
                System.err.println(e.getMessage());
                System.exit(1);
            }
        }
    }

    private void refresh() {
        stop.setEnabled(reader != null || !sp80022.idle());
        Reader current = reader;
        if (current == null) {
            return;
        }
        String outcome = current.outcome;
        Stats.Snapshot snapshot = current.stats.snapshot();
        for (Views.View view : views) {
            view.show(snapshot);
        }
        lag.show(snapshot);
        runLengths.show(snapshot);
        spectrumView.show(snapshot);
        autocorrelation.show(snapshot);
        randomWalk.show(snapshot);
        maze.show(snapshot);
        sky.offer(snapshot, outcome != null);
        city.offer(snapshot, outcome != null);
        numberDraw.offer(snapshot, outcome != null);
        kaleidoscope.offer(snapshot, outcome != null);
        if (outcome != null) {
            status.setText(outcome.replace('\n', ' '));
            reader = null;
            if (deviceInfo.getText().isEmpty()) {
                showDevice();
            }
            if (snapshotFile != null) {
                Timer wait = new Timer(500, null);
                wait.addActionListener(e -> {
                    if (sp80022.idle()) {
                        wait.stop();
                        sp80022.summarize();
                        saveSnapshotAndExit(snapshot, outcome);
                    }
                });
                wait.setInitialDelay(800);
                wait.start();
            }
        }
    }

    private void saveSnapshotAndExit(Stats.Snapshot s, String outcome) {
        JComponent content = (JComponent) frame.getContentPane();
        BufferedImage image = new BufferedImage(content.getWidth(), content.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        content.paint(g);
        g.dispose();
        try {
            ImageIO.write(image, "png", new File(snapshotFile));
        } catch (IOException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
        System.out.printf("status=%s%nbytes=%d ones=%.6f mean=%.4f entropy=%.6f chi=%.2f p=%.4f serial=%.6f%n",
                outcome, s.bytes, s.onesFraction, s.mean, s.entropy, s.chiSquare, s.chiP,
                s.serialCorrelation);
        System.exit(s.bytes > 0 ? 0 : 1);
    }

    private static void usage() {
        System.out.println("Options:\n"
                + "  --source swrng|file|random|biased|sticky|randu\n"
                + "  --file PATH       input file (implies --source file)\n"
                + "  --swrng PATH      location of the swrng utility (swrawrandom must be beside it)\n"
                + "  --mode default|sha256|sha512|xorshift64|nopp|noise0|noise1\n"
                + "  --device N        device number as listed by 'swrng -ld'\n"
                + "  --mb N            number of megabytes (10^6 bytes) to read\n"
                + "  --p N             probability for the biased and sticky sources\n"
                + "  --kaleidoscope    open on the kaleidoscope tab\n"
                + "  --maze            open on the maze walker tab\n"
                + "  --draw            open on the number draw tab\n"
                + "  --city            open on the city tab\n"
                + "  --sky             open on the night sky tab\n"
                + "  --lag3d           open on the 3D lag plot tab\n"
                + "  --runs            open on the run lengths tab\n"
                + "  --spectrum        open on the spectrum tab\n"
                + "  --autocorrelation open on the autocorrelation tab\n"
                + "  --walk            open on the random walk tab\n"
                + "  --sts             open on the SP 800-22 tests tab\n"
                + "  --start           start reading immediately\n"
                + "  --snapshot PNG    read, save the window as an image, print statistics and exit");
    }

    private void showDemo(JComponent demo) {
        tabs.setSelectedComponent(demos);
        demos.setSelectedComponent(demo);
    }

    private boolean apply(String[] args) {
        boolean autoStart = false;
        for (int i = 0; i < args.length; i++) {
            String option = args[i];
            if (option.equals("--start")) {
                autoStart = true;
                continue;
            }
            if (option.equals("--sky")) {
                showDemo(sky);
                continue;
            }
            if (option.equals("--lag3d")) {
                tabs.setSelectedComponent(lag);
                continue;
            }
            if (option.equals("--runs")) {
                tabs.setSelectedComponent(runLengths);
                continue;
            }
            if (option.equals("--spectrum")) {
                tabs.setSelectedComponent(spectrumView);
                continue;
            }
            if (option.equals("--autocorrelation")) {
                tabs.setSelectedComponent(autocorrelation);
                continue;
            }
            if (option.equals("--walk")) {
                tabs.setSelectedComponent(randomWalk);
                continue;
            }
            if (option.equals("--sts")) {
                tabs.setSelectedComponent(sp80022);
                continue;
            }
            if (option.equals("--city")) {
                showDemo(city);
                continue;
            }
            if (option.equals("--draw")) {
                showDemo(numberDraw);
                continue;
            }
            if (option.equals("--maze")) {
                showDemo(maze);
                continue;
            }
            if (option.equals("--kaleidoscope")) {
                showDemo(kaleidoscope);
                continue;
            }
            if (i + 1 >= args.length) {
                throw new IllegalArgumentException("Unknown option or missing value: " + option);
            }
            String value = args[++i];
            switch (option) {
                case "--source":
                    int index = java.util.Arrays.asList(SOURCE_KEYS).indexOf(value);
                    if (index < 0) {
                        throw new IllegalArgumentException("Unknown source: " + value);
                    }
                    source.setSelectedIndex(index);
                    break;
                case "--file":
                    source.setSelectedIndex(1);
                    filePath.setText(value);
                    break;
                case "--swrng":
                    swrngPath.setText(value);
                    break;
                case "--mode":
                    int found = -1;
                    for (int m = 0; m < MODES.length; m++) {
                        if (MODES[m].startsWith(value + " ")) {
                            found = m;
                        }
                    }
                    if (found < 0) {
                        throw new IllegalArgumentException("Unknown mode: " + value);
                    }
                    mode.setSelectedIndex(found);
                    break;
                case "--device":
                    device.setValue(Integer.parseInt(value));
                    break;
                case "--mb":
                    megabytes.setValue(Double.parseDouble(value));
                    break;
                case "--p":
                    probability.setValue(Double.parseDouble(value));
                    break;
                case "--snapshot":
                    snapshotFile = value;
                    autoStart = true;
                    break;
                default:
                    throw new IllegalArgumentException("Unknown option: " + option);
            }
        }
        return autoStart;
    }

    public static void main(String[] args) {
        if (args.length == 1 && (args[0].equals("-h") || args[0].equals("--help"))) {
            usage();
            return;
        }
        SwingUtilities.invokeLater(() -> {
            RngVisualizer app = new RngVisualizer();
            boolean autoStart;
            try {
                autoStart = app.apply(args);
            } catch (IllegalArgumentException e) {
                System.err.println(e.getMessage());
                usage();
                System.exit(2);
                return;
            }
            app.frame.pack();
            app.frame.setLocationRelativeTo(null);
            app.frame.setVisible(true);
            if (autoStart) {
                app.start();
            } else {
                app.showDevice();
            }
        });
    }
}
