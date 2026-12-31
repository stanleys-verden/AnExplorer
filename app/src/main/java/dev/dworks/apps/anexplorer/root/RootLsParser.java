package dev.dworks.apps.anexplorer.root;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses {@code ls -l} / {@code ls -la} / {@code ls -ld} output from Android
 * toybox, toolbox and busybox. Handles optional {@code ls -s} block counts,
 * filenames with spaces, device nodes and symlink targets.
 */
public final class RootLsParser {

    private static final Pattern PERMISSIONS = Pattern.compile("^[bcdlps-][rwxsStT-]{9}[.+@]?$");
    private static final Pattern ISO_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern TIME = Pattern.compile("^\\d{1,2}:\\d{2}(?::\\d{2})?$");
    private static final Pattern YEAR = Pattern.compile("^\\d{4}$");
    private static final Pattern MONTH = Pattern.compile("^[A-Za-z]{3}$");
    private static final Pattern NUMBER = Pattern.compile("^\\d+$");

    private RootLsParser() {
    }

    public static final class Entry {
        public final String permissions;
        public final boolean directory;
        public final boolean link;
        public final long size;
        public final long lastModified;
        public final String name;
        public final String linkTarget;

        public Entry(String permissions, boolean directory, boolean link, long size,
                     long lastModified, String name, String linkTarget) {
            this.permissions = permissions;
            this.directory = directory;
            this.link = link;
            this.size = size;
            this.lastModified = lastModified;
            this.name = name;
            this.linkTarget = linkTarget;
        }

        public boolean isDirectoryLike() {
            return directory || link;
        }
    }

    public static boolean isSkippable(String line) {
        if (line == null) {
            return true;
        }
        String trimmed = line.trim();
        return trimmed.length() == 0 || trimmed.startsWith("total ");
    }

    public static Entry parse(String line) {
        if (isSkippable(line)) {
            return null;
        }

        String remaining = line.trim();
        String first = nextToken(remaining);
        if (first == null) {
            return null;
        }

        if (NUMBER.matcher(first).matches()) {
            remaining = remaining.substring(first.length()).trim();
            first = nextToken(remaining);
            if (first == null) {
                return null;
            }
        }

        if (!PERMISSIONS.matcher(first).matches()) {
            return null;
        }

        String permissions = first;
        remaining = remaining.substring(first.length()).trim();

        String nlink = nextToken(remaining);
        if (nlink == null) {
            return null;
        }
        remaining = remaining.substring(nlink.length()).trim();

        String owner = nextToken(remaining);
        if (owner == null) {
            return null;
        }
        remaining = remaining.substring(owner.length()).trim();

        String group = nextToken(remaining);
        if (group == null) {
            return null;
        }
        remaining = remaining.substring(group.length()).trim();

        SizeAndRest sizeAndRest = parseSize(remaining);
        if (sizeAndRest == null) {
            return null;
        }

        DateAndName dateAndName = parseDateAndName(sizeAndRest.rest);
        if (dateAndName == null || dateAndName.name.length() == 0) {
            return null;
        }

        String name = dateAndName.name;
        String linkTarget = null;
        int arrow = name.indexOf(" -> ");
        if (arrow >= 0) {
            linkTarget = name.substring(arrow + 4);
            name = name.substring(0, arrow);
        }

        if (".".equals(name) || "..".equals(name)) {
            return null;
        }

        boolean directory = permissions.charAt(0) == 'd';
        boolean link = permissions.charAt(0) == 'l';
        return new Entry(permissions, directory, link, sizeAndRest.size,
                dateAndName.lastModified, name, linkTarget);
    }

    private static SizeAndRest parseSize(String remaining) {
        String first = nextToken(remaining);
        if (first == null) {
            return null;
        }

        if (first.endsWith(",") && NUMBER.matcher(first.substring(0, first.length() - 1)).matches()) {
            remaining = remaining.substring(first.length()).trim();
            String minor = nextToken(remaining);
            if (minor == null || !NUMBER.matcher(minor).matches()) {
                return null;
            }
            remaining = remaining.substring(minor.length()).trim();
            return new SizeAndRest(0, remaining);
        }

        if (NUMBER.matcher(first).matches()) {
            remaining = remaining.substring(first.length()).trim();
            String maybeMinor = nextToken(remaining);
            if (maybeMinor != null && NUMBER.matcher(maybeMinor).matches()) {
                String afterMinor = remaining.substring(maybeMinor.length()).trim();
                String maybeDate = nextToken(afterMinor);
                if (maybeDate != null && looksLikeDateStart(maybeDate)) {
                    return new SizeAndRest(0, afterMinor);
                }
            }
            long size = 0;
            try {
                size = Long.parseLong(first);
            } catch (NumberFormatException ignored) {
            }
            return new SizeAndRest(size, remaining);
        }

        return null;
    }

    private static DateAndName parseDateAndName(String remaining) {
        String first = nextToken(remaining);
        if (first == null) {
            return null;
        }

        if (ISO_DATE.matcher(first).matches()) {
            remaining = remaining.substring(first.length()).trim();
            String time = nextToken(remaining);
            if (time == null || !TIME.matcher(time).matches()) {
                return null;
            }
            remaining = remaining.substring(time.length()).trim();
            return new DateAndName(parseIso(first, time), remaining);
        }

        if (MONTH.matcher(first).matches()) {
            remaining = remaining.substring(first.length()).trim();
            String day = nextToken(remaining);
            if (day == null) {
                return null;
            }
            remaining = remaining.substring(day.length()).trim();
            String third = nextToken(remaining);
            if (third == null) {
                return null;
            }
            remaining = remaining.substring(third.length()).trim();
            return new DateAndName(parseMonthDate(first, day, third), remaining);
        }

        return null;
    }

    private static boolean looksLikeDateStart(String token) {
        return ISO_DATE.matcher(token).matches() || MONTH.matcher(token).matches();
    }

    private static long parseIso(String date, String time) {
        String pattern = time.length() > 5 ? "yyyy-MM-dd HH:mm:ss" : "yyyy-MM-dd HH:mm";
        return parseWith(pattern, date + " " + time);
    }

    private static long parseMonthDate(String month, String day, String third) {
        if (TIME.matcher(third).matches()) {
            Calendar calendar = Calendar.getInstance(Locale.US);
            int year = calendar.get(Calendar.YEAR);
            long parsed = parseWith("yyyy MMM d HH:mm", year + " " + month + " " + day + " " + third);
            if (parsed > calendar.getTimeInMillis() + 24L * 60L * 60L * 1000L) {
                parsed = parseWith("yyyy MMM d HH:mm", (year - 1) + " " + month + " " + day + " " + third);
            }
            return parsed;
        }
        if (YEAR.matcher(third).matches()) {
            return parseWith("MMM d yyyy", month + " " + day + " " + third);
        }
        return 0;
    }

    private static long parseWith(String pattern, String value) {
        try {
            SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
            format.setLenient(false);
            return format.parse(value).getTime();
        } catch (ParseException e) {
            return 0;
        }
    }

    private static String nextToken(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() == 0) {
            return null;
        }
        int index = 0;
        while (index < trimmed.length() && !Character.isWhitespace(trimmed.charAt(index))) {
            index++;
        }
        return trimmed.substring(0, index);
    }

    private static final class SizeAndRest {
        final long size;
        final String rest;

        SizeAndRest(long size, String rest) {
            this.size = size;
            this.rest = rest;
        }
    }

    private static final class DateAndName {
        final long lastModified;
        final String name;

        DateAndName(long lastModified, String name) {
            this.lastModified = lastModified;
            this.name = name;
        }
    }
}
