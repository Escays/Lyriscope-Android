package dev.lyriscope.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class LyricsProviderSelectionPlan {
    /** The selection key a reader's own catalogue pick and a manual search both carry. */
    static final String MANUAL_SELECTION = "manual";

    private static final String[] TYPES = new String[]{
            LyricsProviderSettings.TYPE_KARAOKE,
            LyricsProviderSettings.TYPE_SYNCED,
            LyricsProviderSettings.TYPE_PLAIN
    };

    final List<LyricsProviderSettings.ProviderConfig> providers;
    final List<Attempt> attempts;

    private LyricsProviderSelectionPlan(
            List<LyricsProviderSettings.ProviderConfig> providers,
            List<Attempt> attempts
    ) {
        this.providers = Collections.unmodifiableList(new ArrayList<>(providers));
        this.attempts = Collections.unmodifiableList(new ArrayList<>(attempts));
    }

    static LyricsProviderSelectionPlan create(LyricsProviderSettings.Snapshot settings) {
        if (settings == null) {
            return new LyricsProviderSelectionPlan(Collections.emptyList(), Collections.emptyList());
        }
        List<LyricsProviderSettings.ProviderConfig> providers = settings.enabledProviders();
        List<Attempt> attempts = new ArrayList<>();
        // Generating lrc.red word timing first needs every source checked for karaoke lyrics.
        if (settings.typeFirst || settings.automaticWordSyncFallback()) {
            for (String type : TYPES) {
                for (LyricsProviderSettings.ProviderConfig config : providers) {
                    if (canParticipate(config, type)) {
                        attempts.add(new Attempt(config, type));
                    }
                }
            }
        } else {
            for (LyricsProviderSettings.ProviderConfig config : providers) {
                for (String type : TYPES) {
                    if (canParticipate(config, type)) {
                        attempts.add(new Attempt(config, type));
                    }
                }
            }
        }
        return new LyricsProviderSelectionPlan(providers, attempts);
    }

    /**
     * The richer lyric type this result's own source could have returned but the reader switched off.
     * A source shown without a timeline while its "synced" chip is off is not a catalogue gap: the
     * status line has to say so and offer the switch, or the reader searches elsewhere for nothing.
     * A per-track pick and a manual search both bypass the type switches, so neither is flagged.
     */
    static String blockedRicherType(
            LyricsResult result,
            LyricsProviderSettings.Snapshot settings
    ) {
        if (result == null || result.lines.isEmpty() || result.karaoke || settings == null) {
            return "";
        }
        if (MANUAL_SELECTION.equals(result.selectionPolicyKey)) {
            return "";
        }
        LyricsProviderSettings.ProviderConfig config = settings.config(result.providerId);
        if (config == null || !config.enabled) {
            return "";
        }
        if (LyricsProviderSettings.PROVIDER_LRC_RED.equals(config.provider.id)) {
            // lrc.red generates word timing on demand, so its karaoke chip never withholds a timeline.
            return "";
        }
        if (!hasTimedLines(result.lines)) {
            if (config.provider.synced && !config.synced) return LyricsProviderSettings.TYPE_SYNCED;
            if (config.provider.nativeKaraoke && !config.karaoke) return LyricsProviderSettings.TYPE_KARAOKE;
            return "";
        }
        return config.provider.nativeKaraoke && !config.karaoke ? LyricsProviderSettings.TYPE_KARAOKE : "";
    }

    private static boolean hasTimedLines(List<LyricsLine> lines) {
        for (LyricsLine line : lines) {
            if (line != null && line.isTimed()) return true;
        }
        return false;
    }

    static boolean shouldRecheckCachedResult(
            LyricsResult result,
            LyricsProviderSettings.Snapshot settings,
            String resolvedIsrc
    ) {
        if (result == null || result.lines.isEmpty() || settings == null
                || MANUAL_SELECTION.equals(result.selectionPolicyKey)) {
            return false;
        }
        String normalizedIsrc = TrackSnapshot.normalizeIsrc(resolvedIsrc);
        if (normalizedIsrc.isEmpty() || result.karaoke) {
            return false;
        }
        // Native ISRC can arrive after a non-karaoke provider has already populated the cache.
        // Recheck once so ISRC-indexed karaoke providers (e.g. Open Lyrics, lrc.red) can upgrade it.
        return !normalizedIsrc.equals(result.isrc);
    }

    private static boolean canParticipate(
            LyricsProviderSettings.ProviderConfig config,
            String type
    ) {
        if (config == null || !config.enabled || !config.allows(type)) {
            return false;
        }
        if (LyricsProviderSettings.TYPE_KARAOKE.equals(type)) {
            return config.provider.nativeKaraoke;
        }
        if (LyricsProviderSettings.TYPE_SYNCED.equals(type)) {
            return config.provider.synced;
        }
        return config.provider.plain;
    }

    static final class Attempt {
        final LyricsProviderSettings.ProviderConfig config;
        final String type;

        Attempt(LyricsProviderSettings.ProviderConfig config, String type) {
            this.config = config;
            this.type = type;
        }

        String key() {
            return config.provider.id + ":" + type;
        }
    }
}
