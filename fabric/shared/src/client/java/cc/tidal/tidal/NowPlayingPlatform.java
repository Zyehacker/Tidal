/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class NowPlayingPlatform {
    private static final String OS = System.getProperty("os.name", "")
            .toLowerCase(Locale.ROOT);
    private static final boolean AVAILABLE = isWindows() || isLinux();

    private NowPlayingPlatform() {}

    public static boolean supported() {
        return AVAILABLE;
    }

    static boolean isWindows() {
        return OS.startsWith("windows");
    }

    static boolean isLinux() {
        return OS.startsWith("linux");
    }

}
