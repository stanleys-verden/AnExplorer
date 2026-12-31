package dev.dworks.apps.anexplorer.root;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs commands through an already-installed {@code su} binary. This talks to
 * Magisk, SuperSU or another existing root manager; it does not grant root.
 */
public final class RootShell {

    private static final String TAG = "RootShell";
    private static final long COMMAND_TIMEOUT_MS = 60L * 1000L;

    private static volatile Boolean sAccessGranted;
    private static volatile String sSuBinary;
    private static volatile Boolean sMountMaster;

    private RootShell() {
    }

    public static final class Result {
        public final int exitCode;
        public final String stdout;
        public final String stderr;
        public final boolean timedOut;

        public Result(int exitCode, String stdout, String stderr, boolean timedOut) {
            this.exitCode = exitCode;
            this.stdout = stdout == null ? "" : stdout;
            this.stderr = stderr == null ? "" : stderr;
            this.timedOut = timedOut;
        }

        public boolean isSuccess() {
            return !timedOut && exitCode == 0;
        }

        public List<String> stdoutLines() {
            ArrayList<String> lines = new ArrayList<String>();
            if (stdout.length() == 0) {
                return lines;
            }
            String[] split = stdout.split("\n", -1);
            for (int i = 0; i < split.length; i++) {
                String line = split[i];
                if (line.endsWith("\r")) {
                    line = line.substring(0, line.length() - 1);
                }
                if (i == split.length - 1 && line.length() == 0) {
                    continue;
                }
                lines.add(line);
            }
            return lines;
        }
    }

    public static boolean isSuPresent() {
        return findSuBinary() != null || RootPaths.findFirstPresent(RootPaths.MAGISK_CANDIDATES) != null;
    }

    public static boolean hasRootAccess() {
        if (sAccessGranted != null) {
            return sAccessGranted.booleanValue();
        }
        Result result = run("id");
        boolean granted = result.isSuccess() && result.stdout.contains("uid=0");
        sAccessGranted = Boolean.valueOf(granted);
        return granted;
    }

    public static Boolean cachedAccess() {
        return sAccessGranted;
    }

    public static Result run(String command) {
        Process process = null;
        StreamCollector stdout = null;
        StreamCollector stderr = null;
        try {
            process = start(command, false);
            stdout = new StreamCollector(process.getInputStream());
            stderr = new StreamCollector(process.getErrorStream());
            stdout.start();
            stderr.start();

            boolean finished = waitFor(process, COMMAND_TIMEOUT_MS);
            stdout.joinQuietly();
            stderr.joinQuietly();

            if (!finished) {
                process.destroy();
                sAccessGranted = Boolean.FALSE;
                return new Result(-1, stdout.asString(), stderr.asString(), true);
            }

            int exit = process.exitValue();
            Result result = new Result(exit, stdout.asString(), stderr.asString(), false);
            if (result.isSuccess() && command.equals("id") && result.stdout.contains("uid=0")) {
                sAccessGranted = Boolean.TRUE;
            } else if (!result.isSuccess() && (command.equals("id") || looksLikeDenied(result))) {
                sAccessGranted = Boolean.FALSE;
            } else if (result.isSuccess()) {
                sAccessGranted = Boolean.TRUE;
            }
            if (!result.isSuccess()) {
                Log.e(TAG, "Command failed (" + exit + "): " + command + " / " + result.stderr);
                if (shouldUseMountMaster() && looksLikeUnsupportedOption(result)) {
                    sMountMaster = Boolean.FALSE;
                    return run(command);
                }
            }
            return result;
        } catch (Exception e) {
            Log.e(TAG, "Unable to run root command: " + command, e);
            sAccessGranted = Boolean.FALSE;
            return new Result(-1, "", e.getMessage(), false);
        } finally {
            if (process != null) {
                closeQuietly(process.getOutputStream());
                closeQuietly(process.getInputStream());
                closeQuietly(process.getErrorStream());
            }
        }
    }

    public static InputStream openRead(String path) throws IOException {
        Process process = start("cat " + RootPaths.quote(path), false);
        drainInBackground(process.getErrorStream());
        return new ProcessInputStream(process, process.getInputStream());
    }

    public static OutputStream openWrite(String path) throws IOException {
        Process process = start("cat > " + RootPaths.quote(path), false);
        drainInBackground(process.getErrorStream());
        drainInBackground(process.getInputStream());
        return new ProcessOutputStream(process, process.getOutputStream());
    }

    private static Process start(String command, boolean forceNoMountMaster) throws IOException {
        String su = findSuBinary();
        if (su == null) {
            su = "su";
        }

        boolean mountMaster = !forceNoMountMaster && shouldUseMountMaster();
        try {
            return startProcess(su, mountMaster, command);
        } catch (IOException first) {
            if (mountMaster) {
                sMountMaster = Boolean.FALSE;
                return startProcess(su, false, command);
            }
            throw first;
        }
    }

    private static Process startProcess(String su, boolean mountMaster, String command) throws IOException {
        ArrayList<String> args = new ArrayList<String>();
        args.add(su);
        if (mountMaster) {
            args.add("--mount-master");
        }
        args.add("-c");
        args.add(command);
        ProcessBuilder builder = new ProcessBuilder(args);
        builder.redirectErrorStream(false);
        return builder.start();
    }

    private static boolean shouldUseMountMaster() {
        if (sMountMaster != null) {
            return sMountMaster.booleanValue();
        }
        boolean magisk = RootPaths.findFirstPresent(RootPaths.MAGISK_CANDIDATES) != null;
        sMountMaster = Boolean.valueOf(magisk);
        return magisk;
    }

    private static String findSuBinary() {
        if (sSuBinary != null) {
            return sSuBinary;
        }
        String found = RootPaths.findFirstPresent(RootPaths.SU_CANDIDATES);
        if (found == null) {
            found = RootPaths.findSuOnPath(System.getenv("PATH"));
        }
        sSuBinary = found;
        return found;
    }

    private static boolean looksLikeUnsupportedOption(Result result) {
        String stderr = result.stderr.toLowerCase();
        return stderr.contains("unrecognized")
                || stderr.contains("unknown option")
                || stderr.contains("invalid option")
                || stderr.contains("illegal option");
    }

    private static boolean looksLikeDenied(Result result) {
        String stderr = result.stderr.toLowerCase();
        return stderr.contains("permission denied")
                || stderr.contains("not allowed")
                || stderr.contains("access denied")
                || stderr.contains("su: not found");
    }

    private static boolean waitFor(Process process, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try {
                process.exitValue();
                return true;
            } catch (IllegalThreadStateException stillRunning) {
                try {
                    Thread.sleep(40);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        return false;
    }

    private static void drainInBackground(final InputStream stream) {
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                byte[] buffer = new byte[1024];
                try {
                    while (stream.read(buffer) != -1) {
                        // discard
                    }
                } catch (IOException ignored) {
                } finally {
                    closeQuietly(stream);
                }
            }
        }, "RootShell-drain");
        thread.setDaemon(true);
        thread.start();
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
        }
    }

    private static final class StreamCollector extends Thread {
        private final InputStream input;
        private final ByteArrayOutputStream output = new ByteArrayOutputStream();

        StreamCollector(InputStream input) {
            super("RootShell-collect");
            this.input = input;
            setDaemon(true);
        }

        @Override
        public void run() {
            byte[] buffer = new byte[4096];
            try {
                int read;
                while ((read = input.read(buffer)) != -1) {
                    output.write(buffer, 0, read);
                }
            } catch (IOException ignored) {
            }
        }

        void joinQuietly() {
            try {
                join(5000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        String asString() {
            try {
                return output.toString("UTF-8");
            } catch (Exception e) {
                return output.toString();
            }
        }
    }

    private static final class ProcessInputStream extends InputStream {
        private final Process process;
        private final InputStream delegate;

        ProcessInputStream(Process process, InputStream delegate) {
            this.process = process;
            this.delegate = delegate;
        }

        @Override
        public int read() throws IOException {
            return delegate.read();
        }

        @Override
        public int read(byte[] buffer, int offset, int count) throws IOException {
            return delegate.read(buffer, offset, count);
        }

        @Override
        public void close() throws IOException {
            try {
                delegate.close();
            } finally {
                process.destroy();
            }
        }
    }

    private static final class ProcessOutputStream extends OutputStream {
        private final Process process;
        private final OutputStream delegate;

        ProcessOutputStream(Process process, OutputStream delegate) {
            this.process = process;
            this.delegate = delegate;
        }

        @Override
        public void write(int oneByte) throws IOException {
            delegate.write(oneByte);
        }

        @Override
        public void write(byte[] buffer, int offset, int count) throws IOException {
            delegate.write(buffer, offset, count);
        }

        @Override
        public void flush() throws IOException {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            try {
                delegate.close();
            } finally {
                waitFor(process, COMMAND_TIMEOUT_MS);
                process.destroy();
            }
        }
    }
}
