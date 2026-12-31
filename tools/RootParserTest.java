import dev.dworks.apps.anexplorer.root.RootLsParser;
import dev.dworks.apps.anexplorer.root.RootPaths;

public class RootParserTest {
    private static int failures = 0;

    public static void main(String[] args) {
        testToyboxDirectory();
        testToyboxFileWithSpaces();
        testBlockCountPrefix();
        testSymlink();
        testBusyboxMonthDate();
        testDeviceNode();
        testSkipDotEntries();
        testHiddenName();
        testQuoteAndJoin();
        testIsoSeconds();
        testGnuNumericGroup();

        if (failures > 0) {
            System.err.println(failures + " test(s) failed");
            System.exit(1);
        }
        System.out.println("All root parser tests passed");
    }

    private static void testToyboxDirectory() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "drwxr-xr-x  12 root root 4096 2024-03-15 09:41 system");
        assertNotNull("toybox directory", entry);
        assertTrue("toybox directory type", entry.directory);
        assertEquals("toybox directory name", "system", entry.name);
        assertEquals("toybox directory size", 4096L, entry.size);
        assertTrue("toybox directory date", entry.lastModified > 0);
    }

    private static void testToyboxFileWithSpaces() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "-rw-r--r-- 1 root root 1234 2024-03-15 09:41 my file.txt");
        assertNotNull("spaced file", entry);
        assertTrue("spaced file type", !entry.directory);
        assertEquals("spaced file name", "my file.txt", entry.name);
        assertEquals("spaced file size", 1234L, entry.size);
    }

    private static void testBlockCountPrefix() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "4 drwxr-xr-x 2 root root 4096 2024-01-02 03:04 data");
        assertNotNull("ls -ls directory", entry);
        assertTrue("ls -ls directory type", entry.directory);
        assertEquals("ls -ls directory name", "data", entry.name);
    }

    private static void testSymlink() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "lrwxrwxrwx 1 root root 21 2024-03-15 09:41 sdcard -> /storage/self/primary");
        assertNotNull("symlink", entry);
        assertTrue("symlink treated as directory-like", entry.isDirectoryLike());
        assertEquals("symlink name", "sdcard", entry.name);
        assertEquals("symlink target", "/storage/self/primary", entry.linkTarget);
    }

    private static void testBusyboxMonthDate() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "-rw-r--r-- 1 root root 88 Jan 15 2020 hosts");
        assertNotNull("busybox file", entry);
        assertEquals("busybox file name", "hosts", entry.name);
        assertTrue("busybox file date", entry.lastModified > 0);
    }

    private static void testDeviceNode() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "crw-rw-rw- 1 root root 1, 3 2024-03-15 09:41 null");
        assertNotNull("device node", entry);
        assertEquals("device node name", "null", entry.name);
        assertTrue("device node not directory", !entry.directory);
    }

    private static void testSkipDotEntries() {
        assertNull("skip .", RootLsParser.parse("drwxr-xr-x 2 root root 4096 2024-03-15 09:41 ."));
        assertNull("skip ..", RootLsParser.parse("drwxr-xr-x 2 root root 4096 2024-03-15 09:41 .."));
        assertNull("skip total", RootLsParser.parse("total 42"));
    }

    private static void testHiddenName() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "-rw------- 1 root root 10 2024-03-15 09:41 .secret");
        assertNotNull("hidden file", entry);
        assertEquals("hidden file name", ".secret", entry.name);
    }

    private static void testQuoteAndJoin() {
        assertEquals("join root", "/system", RootPaths.join("/", "system"));
        assertEquals("join nested", "/system/etc", RootPaths.join("/system", "etc"));
        assertEquals("quote spaces", "'/sdcard/my file'", RootPaths.quote("/sdcard/my file"));
        assertEquals("quote apostrophe", "'it'\\''s'", RootPaths.quote("it's"));
    }

    private static void testIsoSeconds() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "-rw-r--r-- 1 root root 5 2024-03-15 09:41:22 with-seconds");
        assertNotNull("seconds date", entry);
        assertEquals("seconds name", "with-seconds", entry.name);
        assertTrue("seconds parsed", entry.lastModified > 0);
    }

    private static void testGnuNumericGroup() {
        RootLsParser.Entry entry = RootLsParser.parse(
                "drwxr-xr-x 1 Docker 197121       0 Dec 30 00:19 agent");
        assertNotNull("gnu directory", entry);
        assertTrue("gnu directory type", entry.directory);
        assertEquals("gnu directory name", "agent", entry.name);
    }

    private static void assertNotNull(String name, Object value) {
        if (value == null) {
            fail(name, "expected value");
        }
    }

    private static void assertNull(String name, Object value) {
        if (value != null) {
            fail(name, "expected null");
        }
    }

    private static void assertTrue(String name, boolean value) {
        if (!value) {
            fail(name, "expected true");
        }
    }

    private static void assertEquals(String name, String expected, String actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            fail(name, "expected [" + expected + "] but was [" + actual + "]");
        }
    }

    private static void assertEquals(String name, long expected, long actual) {
        if (expected != actual) {
            fail(name, "expected [" + expected + "] but was [" + actual + "]");
        }
    }

    private static void fail(String name, String message) {
        failures++;
        System.err.println("FAIL " + name + ": " + message);
    }
}
