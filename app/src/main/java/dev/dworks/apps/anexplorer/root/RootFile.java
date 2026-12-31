package dev.dworks.apps.anexplorer.root;

import java.io.File;

import dev.dworks.apps.anexplorer.misc.FileUtils;

import static java.io.File.separatorChar;

public class RootFile {

	private boolean isValid = true;
	private String  name = "";
	private String permission = "";
	private long length = 0;
    private int type = 0;
    private String path;
    private long lastModified = 0;
    private boolean resolved = false;

    public RootFile(String path) {
    	this.path = fixSlashes(path);
		name = FileUtils.getName(this.path);
        if (name == null || name.length() == 0) {
            name = "/";
        }
	}

    public void resolve() {
        if (resolved) {
            return;
        }
        applyStat(RootCommands.stat(this.path));
        resolved = true;
    }

    public RootFile(RootFile target, RootLsParser.Entry entry) {
        applyEntry(target.getAbsolutePath(), entry, false);
    }

    public RootFile(RootLsParser.Entry entry) {
        applyEntry("", entry, true);
    }
    
	public RootFile(RootFile target, String result) {
        RootLsParser.Entry entry = RootLsParser.parse(result);
        if (entry == null) {
            isValid = false;
            return;
        }
        applyEntry(target.getAbsolutePath(), entry, false);
	}

    public RootFile(String target, String result) {
        name = result;
        path = fixSlashes(RootPaths.join(target, name));
        applyStat(RootCommands.stat(path));
    }

    private void applyEntry(String parentPath, RootLsParser.Entry entry, boolean absoluteName) {
        permission = entry.permissions;
        name = entry.name;
        length = entry.size;
        lastModified = entry.lastModified;
        type = entry.isDirectoryLike() ? 0 : 1;
        if (absoluteName || (name != null && name.startsWith("/"))) {
            path = fixSlashes(name);
            name = FileUtils.getName(path);
            if (name == null || name.length() == 0) {
                name = "/";
            }
        } else {
            path = fixSlashes(RootPaths.join(parentPath, name));
        }
        isValid = true;
        resolved = true;
    }

    private void applyStat(RootLsParser.Entry entry) {
        if (entry == null) {
            // Keep the path usable so the root folder can still open and list.
            isValid = true;
            type = 0;
            resolved = true;
            return;
        }
        permission = entry.permissions;
        length = entry.size;
        lastModified = entry.lastModified;
        type = entry.isDirectoryLike() ? 0 : 1;
        isValid = true;
        if (entry.name != null && entry.name.length() > 0 && !entry.name.equals(path)
                && !entry.name.startsWith("/")) {
            name = entry.name;
        }
    }
	
	public boolean isValid() {
		return isValid;
	}
	
	public String getName() {
		return name;
	}
	
	public boolean isDirectory() {
		return type == 0;
	}
	
	public boolean isFile() {
		return type == 1;
	}

	public long length() {
		return length;
	}

	public boolean canWrite() {
		return true;
	}

    public String getPermission() {
        return permission;
    }

	// Removes duplicate adjacent slashes and any trailing slash.
	private static String fixSlashes(String origPath) {
		// Remove duplicate adjacent slashes.
		boolean lastWasSlash = false;
		char[] newPath = origPath.toCharArray();
		int length = newPath.length;
		int newLength = 0;
		for (int i = 0; i < length; ++i) {
			char ch = newPath[i];
			if (ch == '/') {
				if (!lastWasSlash) {
					newPath[newLength++] = separatorChar;
					lastWasSlash = true;
				}
			} else {
				newPath[newLength++] = ch;
				lastWasSlash = false;
			}
		}
		// Remove any trailing slash (unless this is the root of the file system).
		if (lastWasSlash && newLength > 1) {
			newLength--;
		}
		// Reuse the original string if possible.
		return (newLength != length) ? new String(newPath, 0, newLength) : origPath;
	}

	/**
	 * Returns the pathname of the parent of this file. This is the path up to
	 * but not including the last name. {@code null} is returned if there is no
	 * parent.
	 *
	 * @return this file's parent pathname or {@code null}.
	 */
	public String getParent() {
		int length = path.length(), firstInPath = 0;
		if (separatorChar == '\\' && length > 2 && path.charAt(1) == ':') {
			firstInPath = 2;
		}
		int index = path.lastIndexOf(separatorChar);
		if (index == -1 && firstInPath > 0) {
			index = 2;
		}
		if (index == -1 || path.charAt(length - 1) == separatorChar) {
			return null;
		}
		if (path.indexOf(separatorChar) == index
				&& path.charAt(firstInPath) == separatorChar) {
			return path.substring(0, index + 1);
		}
		return path.substring(0, index);
	}

	/**
	 * Returns a new file made from the pathname of the parent of this file.
	 * This is the path up to but not including the last name. {@code null} is
	 * returned when there is no parent.
	 *
	 * @return a new file representing this file's parent or {@code null}.
	 */
	public RootFile getParentFile() {
		String tempParent = getParent();
		if (tempParent == null) {
			return null;
		}
		return new RootFile(tempParent);
	}

	public String getAbsolutePath() {
		return path;
	}

	public String getPath() {
		return path;
	}

	public long getLastModified() {
		return lastModified;
	}
}
