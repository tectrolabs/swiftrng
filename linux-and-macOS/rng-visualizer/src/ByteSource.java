import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A stream of bytes to visualize. read() blocks and returns -1 at the end of the data. */
interface ByteSource extends AutoCloseable {

    int RAW_BLOCK = 16000;

    Object DEVICE_LOCK = new Object();

    int OPEN_RETRIES = 2;

    /** Whether a tool's message says it never got hold of the device, which another program may be using. */
    static boolean couldNotOpen(String message) {
        return Pattern.compile("Could not open serial device|could not be found|Could not find any SwiftRNG device"
                + "|Cannot open device").matcher(message).find();
    }

    /** The description of one device in a device listing, or null if the listing does not give it. */
    static String parseDevice(String listing, int device) {
        Matcher line = Pattern.compile("\\{DevNum=" + device
                                + " DevModel=(\\S+) DevVer=(\\S+) DevS/N=([^\\s}]+)\\}")
                .matcher(listing);
        return line.find() ? line.group(1) + ", version " + line.group(2) + ", S/N " + line.group(3) : null;
    }

    /** Model, version and serial number of a device as reported by "swrng -ld", or null if unavailable. */
    static String describe(File swrng, int device, BooleanSupplier wanted) {
        synchronized (DEVICE_LOCK) {
            if (!wanted.getAsBoolean()) {
                return null;
            }
            Process process = null;
            try {
                process = new ProcessBuilder(swrng.getAbsolutePath(), "-ld")
                        .redirectErrorStream(true).start();
                if (!process.waitFor(20, TimeUnit.SECONDS)) {
                    return null;
                }
                return parseDevice(new String(process.getInputStream().readAllBytes()), device);
            } catch (IOException e) {
                return null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            } finally {
                if (process != null) {
                    process.destroy();
                }
            }
        }
    }

    /** Looks again for a moment if nothing is found, since a read just stopped may not have let go yet. */
    static String describeAfterStop(File swrng, int device) {
        String found = null;
        for (int attempt = 0; found == null && attempt < 3; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(200);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            found = describe(swrng, device, () -> true);
        }
        return found;
    }

    /** Like swiftrng(), but first reports the device's description, while the device is still free. */
    static ByteSource describedSwiftrng(File swrng, String mode, int device, long byteCount,
            Consumer<String> description) throws IOException {
        tool(swrng, mode);
        return new ByteSource() {
            private ByteSource source;
            private boolean closed;
            private boolean delivered;
            private int retries;

            @Override
            public int read(byte[] buffer, int length) throws IOException {
                ByteSource current;
                synchronized (this) {
                    current = source;
                }
                if (current == null) {
                    String found = describeAfterStop(swrng, device);
                    synchronized (this) {
                        if (closed) {
                            return -1;
                        }
                        description.accept(found == null ? "" : found);
                        source = current = swiftrng(swrng, mode, device, byteCount);
                    }
                }
                while (true) {
                    try {
                        int count = current.read(buffer, length);
                        delivered |= count > 0;
                        return count;
                    } catch (IOException e) {
                        if (delivered || retries == OPEN_RETRIES || !couldNotOpen(e.getMessage())) {
                            throw e;
                        }
                        retries++;
                        current.close();
                        try {
                            Thread.sleep(700);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            return -1;
                        }
                        synchronized (this) {
                            if (closed) {
                                return -1;
                            }
                            source = current = swiftrng(swrng, mode, device, byteCount);
                        }
                    }
                }
            }

            @Override
            public synchronized void close() {
                closed = true;
                if (source != null) {
                    source.close();
                }
            }
        };
    }

    int read(byte[] buffer, int length) throws IOException;

    @Override
    void close();

    static ByteSource file(File file) throws IOException {
        if (file.exists() && !file.isFile()) {
            throw new IOException(file + " is not a regular file");
        }
        InputStream in = new FileInputStream(file);
        return new ByteSource() {
            @Override
            public int read(byte[] buffer, int length) throws IOException {
                return in.read(buffer, 0, length);
            }

            @Override
            public void close() {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // nothing to recover when closing a read-only stream
                }
            }
        };
    }

    static ByteSource javaRandom() {
        Random random = new Random();
        return generator(() -> random.nextInt(256));
    }

    /** The top byte of each output of RANDU, a once common generator whose triples lie on 15 planes. */
    static ByteSource randu() {
        int[] state = {(int) (System.nanoTime() & 0x7ffffffe) | 1};
        return generator(() -> {
            state[0] = (state[0] * 65539) & 0x7fffffff;
            return state[0] >>> 23;
        });
    }

    /** Independent bits, each equal to one with probability pOne. */
    static ByteSource biased(double pOne) {
        Random random = new Random();
        return generator(() -> {
            int value = 0;
            for (int bit = 0; bit < 8; bit++) {
                value = (value << 1) | (random.nextDouble() < pOne ? 1 : 0);
            }
            return value;
        });
    }

    /** Balanced bits, each repeating the previous one with probability pRepeat. */
    static ByteSource sticky(double pRepeat) {
        Random random = new Random();
        int[] previous = {0};
        return generator(() -> {
            int value = 0;
            for (int bit = 0; bit < 8; bit++) {
                if (random.nextDouble() >= pRepeat) {
                    previous[0] ^= 1;
                }
                value = (value << 1) | previous[0];
            }
            return value;
        });
    }

    interface NextByte {
        int next();
    }

    /** Wraps a software generator, paced so that the views can be watched as they fill. */
    static ByteSource generator(NextByte generator) {
        return new ByteSource() {
            @Override
            public int read(byte[] buffer, int length) throws IOException {
                int count = Math.min(length, 16384);
                for (int i = 0; i < count; i++) {
                    buffer[i] = (byte) generator.next();
                }
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return -1;
                }
                return count;
            }

            @Override
            public void close() {
            }
        };
    }

    /** The program that serves a mode, which has to exist. */
    static File tool(File swrng, String mode) throws IOException {
        File executable = mode.startsWith("noise")
                ? new File(swrng.getAbsoluteFile().getParentFile(), "swrawrandom") : swrng;
        if (!executable.isFile() || !executable.canExecute()) {
            throw new IOException(executable.getName() + " not found at " + executable.getAbsolutePath()
                    + " (build it in linux-and-macOS/swrng)");
        }
        return executable;
    }

    /** Runs swrng, or swrawrandom for the raw noise modes, and reads the bytes it produces. */
    static ByteSource swiftrng(File swrng, String mode, int device, long byteCount) throws IOException {
        boolean noise = mode.startsWith("noise");
        File executable = tool(swrng, mode);
        List<String> command = new ArrayList<>();
        if (noise) {
            long blocks = (byteCount + RAW_BLOCK - 1) / RAW_BLOCK;
            boolean freeBsd = System.getProperty("os.name").equals("FreeBSD");
            String redirect = freeBsd ? "3>&1 1>&2 2>&3" : "3>&1 1>&2";
            command.addAll(List.of("/bin/sh", "-c", "exec \"$@\" " + redirect, "sh", executable.getAbsolutePath(),
                    Long.toString(blocks), Integer.toString(device), mode.substring("noise".length()),
                    freeBsd ? "/dev/stderr" : "/dev/fd/3"));
        } else {
            command.addAll(List.of(executable.getAbsolutePath(), "-dd", "-fn", "STDOUT",
                    "-nb", Long.toString(byteCount)));
            if (device > 0) {
                command.addAll(List.of("-dn", Integer.toString(device)));
            }
            if (mode.equals("nopp")) {
                command.add("-dpp");
            } else if (!mode.equals("default")) {
                command.addAll(List.of("-ppm", mode.equals("xorshift64") ? mode : mode.toUpperCase()));
            }
        }
        return process(executable.getName(), command);
    }

    static ByteSource process(String name, List<String> command) throws IOException {
        Process process = new ProcessBuilder(command).start();
        Thread killer = new Thread(process::destroy);
        Runtime.getRuntime().addShutdownHook(killer);

        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        Thread errorReader = new Thread(() -> {
            try (InputStream err = process.getErrorStream()) {
                byte[] chunk = new byte[1024];
                int n;
                while ((n = err.read(chunk)) >= 0) {
                    if (errors.size() < 4096) {
                        errors.write(chunk, 0, n);
                    }
                }
            } catch (IOException ignored) {
                // the stream closes when the process is destroyed
            }
        });
        errorReader.setDaemon(true);
        errorReader.start();

        return new ByteSource() {
            private volatile boolean closed;

            @Override
            public int read(byte[] buffer, int length) throws IOException {
                int n = process.getInputStream().read(buffer, 0, length);
                if (n >= 0 || closed) {
                    return n;
                }
                try {
                    int status = process.waitFor();
                    errorReader.join(1000);
                    if (status != 0) {
                        String message = errors.toString()
                                .replaceAll("(?m)^(---|\\*\\*\\*|SwiftRNG device number ).*\\R?", "")
                                .replaceAll("\\R\\s*", " ").trim();
                        throw new IOException(name + " failed (exit " + status + ")"
                                + (message.isEmpty() ? "" : ": " + message));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return -1;
            }

            @Override
            public void close() {
                closed = true;
                process.destroy();
                try {
                    Runtime.getRuntime().removeShutdownHook(killer);
                } catch (IllegalStateException ignored) {
                    // already shutting down
                }
            }
        };
    }
}
