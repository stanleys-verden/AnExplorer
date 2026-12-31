package dev.dworks.apps.anexplorer.root;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Path helpers for root file access. Kept free of Android APIs so listing and
 * quoting can be unit-tested on a plain JVM.
 */
public final class RootPaths {

    public static final String[] SU_CANDIDATES = {
            "/sbin/su",
            "/system/bin/su",
            "/system/xbin/su",
            "/system/sbin/su",
            "/vendor/bin/su",
            "/su/bin/su",
            "/su/xbin/su",
            "/data/local/su",
            "/data/local/bin/su",
            "/data/local/xbin/su",
            "/data/bin/su",
            "/system/bin/failsafe/su",
            "/system/sd/xbin/su",
            "/debug_ramdisk/su",
            "/debug_ramdisk/sbin/su",
            "/sbin/.magisk/su",
            "/debug_ramdisk/.magisk/su"
    };

    public static final String[] MAGISK_CANDIDATES = {
            "/sbin/magisk",
            "/debug_ramdisk/magisk",
            "/data/adb/magisk/magisk",
            "/sbin/.magisk/magisk",
            "/debug_ramdisk/.magisk/magisk"
    };

    private RootPaths() {
    }

    public static String join(String parent, String child) {
        if (parent == null || parent.length() == 0) {
            return child == null ? "" : child;
        }
        if (child == null || child.length() == 0) {
            return parent;
        }
        if (child.charAt(0) == '/') {
            return child;
        }
        if (parent.charAt(parent.length() - 1) == '/') {
            return parent + child;
        }
        return parent + "/" + child;
    }

    /**
     * Quote a string for a POSIX shell using single quotes.
     */
    public static String quote(String value) {
        if (value == null) {
            return "''";
        }
        return "'" + value.replace("'", "'\\''") + "'";
    }

    public static boolean filePresent(String path) {
        if (path == null || path.length() == 0) {
            return false;
        }
        File file = new File(path);
        return file.exists() || file.canExecute();
    }

    public static String findFirstPresent(String[] candidates) {
        if (candidates == null) {
            return null;
        }
        for (int i = 0; i < candidates.length; i++) {
            if (filePresent(candidates[i])) {
                return candidates[i];
            }
        }
        return null;
    }

    public static String findSuOnPath(String pathEnv) {
        if (pathEnv == null || pathEnv.length() == 0) {
            return null;
        }
        String[] parts = pathEnv.split(File.pathSeparator);
        for (int i = 0; i < parts.length; i++) {
            String dir = parts[i];
            if (dir == null || dir.length() == 0) {
                continue;
            }
            String candidate = join(dir, "su");
            if (filePresent(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    public static List<String> existingSuBinaries() {
        ArrayList<String> found = new ArrayList<String>();
        for (int i = 0; i < SU_CANDIDATES.length; i++) {
            if (filePresent(SU_CANDIDATES[i])) {
                found.add(SU_CANDIDATES[i]);
            }
        }
        String fromPath = findSuOnPath(System.getenv("PATH"));
        if (fromPath != null && !found.contains(fromPath)) {
            found.add(fromPath);
        }
        return found;
    }
}
