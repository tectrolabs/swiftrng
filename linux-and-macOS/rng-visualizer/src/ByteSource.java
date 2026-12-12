import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** A stream of bytes to visualize. read() blocks and returns -1 at the end of the data. */
interface ByteSource extends AutoCloseable {

    int RAW_BLOCK = 16000;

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

    /** Runs swrng, or swrawrandom for the raw noise modes, and reads the bytes it produces. */
    static ByteSource swiftrng(File swrng, String mode, int device, long byteCount) throws IOException {
        boolean noise = mode.startsWith("noise");
        File executable = noise ? new File(swrng.getAbsoluteFile().getParentFile(), "swrawrandom") : swrng;
        if (!executable.isFile() || !executable.canExecute()) {
            throw new IOException(executable.getName() + " not found at " + executable.getAbsolutePath()
                    + " (build it in linux-and-macOS/swrng)");
        }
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
