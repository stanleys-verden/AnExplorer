/*
 * Copyright (C) 2014 Simple Explorer
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,
 * MA  02110-1301, USA.
 */

package dev.dworks.apps.anexplorer.root;

import android.util.Log;

import com.stericson.RootTools.RootTools;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class RootCommands {

    private static final String TAG = "RootCommands";

    public static InputStream getFile(String path) {
        try {
            return RootShell.openRead(path);
        } catch (Exception e) {
            Log.e(TAG, "Unable to read " + path, e);
            return null;
        }
    }

    public static InputStream openInputStream(String path) {
        return getFile(path);
    }

    public static OutputStream openOutputStream(String path) {
        try {
            ensureWritable(path);
            return RootShell.openWrite(path);
        } catch (Exception e) {
            Log.e(TAG, "Unable to write " + path, e);
            return null;
        }
    }

    public static boolean writeFile(String path, String text) {
        OutputStream out = null;
        try {
            out = openOutputStream(path);
            if (out == null) {
                return false;
            }
            byte[] bytes = (text == null ? "" : text).getBytes("UTF-8");
            out.write(bytes);
            out.flush();
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Unable to save " + path, e);
            return false;
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    public static InputStream putFile(String path, String text) {
        if (!writeFile(path, text)) {
            return null;
        }
        return new ByteArrayInputStream(new byte[0]);
    }

    public static BufferedReader listFiles(String path) {
        RootShell.Result result = RootShell.run("ls -la " + RootPaths.quote(path));
        if (!result.isSuccess()) {
            return null;
        }
        return readerFor(result.stdout);
    }

    private static volatile boolean sLastListSucceeded = true;

    public static boolean lastListSucceeded() {
        return sLastListSucceeded;
    }

    public static List<RootLsParser.Entry> listEntries(String path, boolean showHidden) {
        ArrayList<RootLsParser.Entry> entries = new ArrayList<RootLsParser.Entry>();
        RootShell.Result result = RootShell.run("ls -la " + RootPaths.quote(path));
        if (!result.isSuccess()) {
            sLastListSucceeded = false;
            return null;
        }
        sLastListSucceeded = true;
        List<String> lines = result.stdoutLines();
        for (int i = 0; i < lines.size(); i++) {
            RootLsParser.Entry entry = RootLsParser.parse(lines.get(i));
            if (entry == null) {
                continue;
            }
            if (!showHidden && entry.name.startsWith(".")) {
                continue;
            }
            entries.add(entry);
        }
        return entries;
    }

    public static ArrayList<String> listFiles(String path, boolean showhidden) {
        ArrayList<String> mDirContent = new ArrayList<String>();
        List<RootLsParser.Entry> entries = listEntries(path, showhidden);
        if (entries == null) {
            return mDirContent;
        }
        for (int i = 0; i < entries.size(); i++) {
            mDirContent.add(RootPaths.join(path, entries.get(i).name));
        }
        return mDirContent;
    }

    public static BufferedReader findFiles(String path, String query) {
        RootShell.Result result = RootShell.run("find " + RootPaths.quote(path)
                + " -iname " + RootPaths.quote("*" + (query == null ? "" : query) + "*")
                + " -exec ls -ld {} \\;");
        if (!result.isSuccess() && result.stdout.length() == 0) {
            return null;
        }
        return readerFor(result.stdout);
    }

    private static BufferedReader readerFor(String text) {
        try {
            return new BufferedReader(new InputStreamReader(
                    new ByteArrayInputStream(text.getBytes("UTF-8")),
                    "UTF-8"));
        } catch (Exception e) {
            return new BufferedReader(new InputStreamReader(
                    new ByteArrayInputStream(text.getBytes())));
        }
    }

    public static List<RootLsParser.Entry> findEntries(String path, String query) {
        ArrayList<RootLsParser.Entry> entries = new ArrayList<RootLsParser.Entry>();
        BufferedReader reader = findFiles(path, query);
        if (reader == null) {
            return entries;
        }
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                RootLsParser.Entry entry = RootLsParser.parse(line);
                if (entry != null) {
                    entries.add(entry);
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Search failed in " + path, e);
        } finally {
            try {
                reader.close();
            } catch (IOException ignored) {
            }
        }
        return entries;
    }

    public static ArrayList<String> findFile(String path, String query) {
        ArrayList<String> mDirContent = new ArrayList<String>();
        List<RootLsParser.Entry> entries = findEntries(path, query);
        for (int i = 0; i < entries.size(); i++) {
            mDirContent.add(entries.get(i).name);
        }
        return mDirContent;
    }

    public static boolean exists(String path) {
        RootShell.Result result = RootShell.run("ls -ld " + RootPaths.quote(path));
        return result.isSuccess() && result.stdout.trim().length() > 0;
    }

    public static boolean isDirectory(String path) {
        RootLsParser.Entry entry = stat(path);
        return entry != null && entry.isDirectoryLike();
    }

    public static RootLsParser.Entry stat(String path) {
        RootShell.Result result = RootShell.run("ls -ld " + RootPaths.quote(path));
        if (!result.isSuccess()) {
            return null;
        }
        List<String> lines = result.stdoutLines();
        for (int i = 0; i < lines.size(); i++) {
            RootLsParser.Entry entry = RootLsParser.parse(lines.get(i));
            if (entry != null) {
                return entry;
            }
        }
        return null;
    }

    public static boolean canAccessRoot() {
        return RootShell.hasRootAccess();
    }

    // Create Directory with root
    public static boolean createRootdir(String parentPath, String name) {
        String path = RootPaths.join(parentPath, name);
        if (exists(path)) {
            return false;
        }

        try {
            ensureWritable(parentPath);
            return RootShell.run("mkdir " + RootPaths.quote(path)).isSuccess() && exists(path);
        } catch (Exception e) {
            Log.e(TAG, "mkdir failed: " + path, e);
        }

        return false;
    }

    // Create file with root
    public static boolean createRootFile(String parentPath, String name) {
        String path = RootPaths.join(parentPath, name);
        if (exists(path)) {
            return false;
        }

        try {
            ensureWritable(parentPath);
            return RootShell.run("touch " + RootPaths.quote(path)).isSuccess() && exists(path);
        } catch (Exception e) {
            Log.e(TAG, "touch failed: " + path, e);
        }

        return false;
    }

    // Move or Copy with Root Access using RootTools library
    public static boolean moveCopyRoot(String old, String newDir) {
        try {
            ensureWritable(newDir);
            String destination = newDir;
            if (isDirectory(newDir)) {
                destination = RootPaths.join(newDir, new File(old).getName());
            }
            return RootShell.run("cp -fr " + RootPaths.quote(old) + " " + RootPaths.quote(destination)).isSuccess();
        } catch (Exception e) {
            Log.e(TAG, "copy failed", e);
        }
        return false;
    }

    // path = currentDir
    // oldName = currentDir + "/" + selected Item
    // name = new name
    public static boolean renameRootTarget(String path, String oldname, String name) {
        if (name == null || name.length() < 1) {
            return false;
        }

        try {
            ensureWritable(path);
            String from = RootPaths.join(path, oldname);
            String to = RootPaths.join(path, name);
            return RootShell.run("mv " + RootPaths.quote(from) + " " + RootPaths.quote(to)).isSuccess();
        } catch (Exception e) {
            Log.e(TAG, "rename failed", e);
        }

        return false;
    }

    // path = currentDir
    // oldName = currentDir + "/" + selected Item
    // name = new name
    public static boolean renameRootTarget(RootFile before, RootFile after) {
        if (after.getName().length() < 1) {
            return false;
        }

        try {
            ensureWritable(before.getParent());
            return RootShell.run("mv " + RootPaths.quote(before.getAbsolutePath()) + " "
                    + RootPaths.quote(after.getAbsolutePath())).isSuccess();
        } catch (Exception e) {
            Log.e(TAG, "rename failed", e);
        }

        return false;
    }

    // Delete file with root
    public static boolean deleteFileRoot(String path) {
        try {
            ensureWritable(path);
            return RootShell.run("rm -rf " + RootPaths.quote(path)).isSuccess() && !exists(path);
        } catch (Exception e) {
            Log.e(TAG, "delete failed: " + path, e);
        }
        return false;
    }

    private static void ensureWritable(String path) {
        if (path == null) {
            return;
        }
        if (isMountedReadWrite(path)) {
            return;
        }
        try {
            RootTools.remount(path, "rw");
        } catch (Exception e) {
            Log.w(TAG, "Unable to remount " + path, e);
        }
        String parent = new File(path).getParent();
        if (parent != null) {
            try {
                RootTools.remount(parent, "rw");
            } catch (Exception ignored) {
            }
        }
    }

    // Check if the mount that contains path is writable
    private static boolean isMountedReadWrite(String path) {
        File mountFile = new File("/proc/mounts");
        if (!mountFile.exists()) {
            return false;
        }

        BufferedReader br = null;
        try {
            br = new BufferedReader(new InputStreamReader(new FileInputStream(mountFile)));
            String bestMount = null;
            String bestLine = null;
            String data;
            while ((data = br.readLine()) != null) {
                String[] parts = data.split(" ");
                if (parts.length < 4) {
                    continue;
                }
                String mountPoint = parts[1].replace("\\040", " ");
                if (path.equals(mountPoint) || path.startsWith(mountPoint.endsWith("/") ? mountPoint : mountPoint + "/")
                        || "/".equals(mountPoint)) {
                    if (bestMount == null || mountPoint.length() > bestMount.length()) {
                        bestMount = mountPoint;
                        bestLine = data;
                    }
                }
            }
            if (bestLine == null) {
                return false;
            }
            String[] parts = bestLine.split(" ");
            String options = parts[3];
            return options.startsWith("rw,") || options.equals("rw") || options.contains(",rw,") || options.endsWith(",rw");
        } catch (Exception e) {
            Log.w(TAG, "Unable to read mounts", e);
            return false;
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    public static boolean changeGroupOwner(File file, String owner, String group) {
        try {
            ensureWritable(file.getAbsolutePath());
            return RootShell.run("chown " + owner + "." + group + " "
                    + RootPaths.quote(file.getAbsolutePath())).isSuccess();
        } catch (Exception e) {
            Log.e(TAG, "chown failed", e);
        }

        return false;
    }

    public static boolean applyPermissions(File file, Permissions permissions) {
        try {
            ensureWritable(file.getAbsolutePath());
            return RootShell.run("chmod " + Permissions.toOctalPermission(permissions) + " "
                    + RootPaths.quote(file.getAbsolutePath())).isSuccess();
        } catch (Exception e) {
            Log.e(TAG, "chmod failed", e);
        }

        return false;
    }

    public static String[] getFileProperties(File file) {
        RootShell.Result result = RootShell.run("ls -ld " + RootPaths.quote(file.getAbsolutePath()));
        if (!result.isSuccess()) {
            return null;
        }
        List<String> lines = result.stdoutLines();
        if (lines.isEmpty()) {
            return null;
        }
        return getAttrs(lines.get(0));
    }

    private static String[] getAttrs(String string) {
        if (string.length() < 10) {
            throw new IllegalArgumentException("Bad ls -l output: " + string);
        }
        final char[] chars = string.toCharArray();

        final String[] results = new String[11];
        int ind = 0;
        final StringBuilder current = new StringBuilder();

        Loop:
        for (int i = 0; i < chars.length; i++) {
            switch (chars[i]) {
                case ' ':
                case '\t':
                    if (current.length() != 0) {
                        results[ind] = current.toString();
                        ind++;
                        current.setLength(0);
                        if (ind == 10) {
                            results[ind] = string.substring(i).trim();
                            break Loop;
                        }
                    }
                    break;

                default:
                    current.append(chars[i]);
                    break;
            }
        }

        return results;
    }

    public static long getTimeinMillis(String date) {
        RootLsParser.Entry dummy = RootLsParser.parse(
                "-rw-r--r-- 1 root root 0 " + date + " dummy");
        return dummy == null ? 0 : dummy.lastModified;
    }
}
