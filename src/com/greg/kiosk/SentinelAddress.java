package com.greg.kiosk;

/**
 * Where Sentinel is on the home network.
 *
 * The address used to be written into three classes, so moving house meant a
 * rebuilt APK. Now /sdcard/sentinel-url.txt decides it, and DEFAULT is only
 * what a device gets before anyone has written that file.
 */
final class SentinelAddress {
    static final String FILE = "/sdcard/sentinel-url.txt";
    static final String DEFAULT = "https://192.168.1.207:9443/";

    private SentinelAddress() {}

    /** Base URL, always ending in a slash. */
    static String base() {
        String configured = read(FILE);
        if (configured == null) return DEFAULT;
        return configured.endsWith("/") ? configured : configured + "/";
    }

    /** True when the URL is on Sentinel itself, whatever its path. */
    static boolean owns(String url) {
        return url != null && url.startsWith(base());
    }

    private static String read(String path) {
        try {
            java.io.File f = new java.io.File(path);
            if (!f.exists()) return null;
            byte[] bytes = new byte[(int) f.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try { in.read(bytes); } finally { in.close(); }
            String s = new String(bytes, "UTF-8").trim();
            return s.length() > 0 ? s : null;
        } catch (Exception e) {
            return null;
        }
    }
}
