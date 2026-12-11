package dev.lyriscope.core;

import java.net.URI;
import java.util.Locale;

final class InAppBrowserUrlPolicy {
    private InAppBrowserUrlPolicy() {
    }

    static boolean isAllowedInitialUrl(String url, boolean creatorLogin) {
        return false;
    }

    static boolean isAllowedCreatorLoginUrl(String url) {
        return false;
    }

    static boolean isExternalHttpUrl(String url) {
        try {
            URI uri = URI.create(url == null ? "" : url.trim());
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            return ("http".equals(scheme) || "https".equals(scheme)) && uri.getHost() != null;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }
}
