package dev.lyriscope.core;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * Picks one readable, stable colour from cover art for the per-song solid background.
 *
 * <p>Average colour alone fails on white covers, on near-black covers and on artwork that is mostly
 * background. The picked colour therefore skips transparent, near-white and near-black samples, keeps
 * the cover's hue and saturation, and clamps brightness into a band where white lyric text keeps a
 * contrast ratio well above 4.5:1. The result depends only on the bitmap, so repainting the same cover
 * always yields the same colour.
 */
final class ArtworkColorPicker {
    private static final int SAMPLE_GRID = 48;
    /** Luminance ceiling for a colour that has to carry white text. */
    private static final float MAX_TINT_LUMINANCE = 0.14f;
    private static final float MAX_SPOTIFY_BOTTOM_LUMINANCE = 0.17f;
    private static final float MIN_VALUE = 0.22f;
    private static final float MAX_VALUE = 0.40f;
    private static final float MIN_SATURATION = 0.24f;
    private static final float MAX_SATURATION = 0.66f;
    /** Text colour the background has to stay readable against. */
    static final int LYRIC_TEXT_COLOR = 0xFFFFFFFF;

    /** Spotify-style palette: a vivid deep card tone plus a top-dark to bottom-light lyrics gradient. */
    static final class SpotifyColors {
        final int cardColor;
        final int topColor;
        final int bottomColor;

        SpotifyColors(int cardColor, int topColor, int bottomColor) {
            this.cardColor = cardColor | 0xFF000000;
            this.topColor = topColor | 0xFF000000;
            this.bottomColor = bottomColor | 0xFF000000;
        }
    }

    private ArtworkColorPicker() {
    }

    /**
     * A colour for the track, chosen the way the reference app does it: AndroidX Palette's
     * darkVibrant swatch, then darkMuted, then the dominant colour, then vibrant, and finally darkened
     * until white text reads on it. A weighted average (what this used to do) averages a cover's two
     * halves into a grey that matches neither.
     */
    static int pick(Bitmap artwork, String fallbackKey) {
        if (artwork == null || artwork.isRecycled() || artwork.getWidth() <= 0 || artwork.getHeight() <= 0) {
            return fallbackFor(fallbackKey);
        }
        Bitmap source = artwork;
        try {
            // The reference decodes the cover at 128 px before extracting; the same size keeps the
            // quantiser's buckets, and therefore the chosen swatch, identical.
            int longest = Math.max(artwork.getWidth(), artwork.getHeight());
            if (longest > 128) {
                float scale = 128f / longest;
                int scaledWidth = Math.max(1, Math.round(artwork.getWidth() * scale));
                int scaledHeight = Math.max(1, Math.round(artwork.getHeight() * scale));
                source = Bitmap.createScaledBitmap(artwork, scaledWidth, scaledHeight, true);
            }
            // AndroidX Palette with its default filters, and the reference's fallback order.
            androidx.palette.graphics.Palette palette =
                    androidx.palette.graphics.Palette.from(source).generate();
            androidx.palette.graphics.Palette.Swatch swatch = palette.getDarkVibrantSwatch();
            if (swatch == null) swatch = palette.getDarkMutedSwatch();
            if (swatch == null) swatch = palette.getDominantSwatch();
            if (swatch == null) swatch = palette.getVibrantSwatch();
            if (swatch == null) return fallbackFor(fallbackKey);
            return readableUnderWhite(swatch.getRgb());
        } catch (Throwable unavailable) {
            return fallbackFor(fallbackKey);
        } finally {
            if (source != artwork && source != null && !source.isRecycled()) {
                source.recycle();
            }
        }
    }

    /**
     * Picks Spotify-style cover colours: chooses the area-dominant non-neutral cover swatch
     * (without letting tiny high-saturation accents override a muted cover), preserves its natural
     * hue and saturation, and normalises perceptual luminance to Spotify's exact top-dark (0.052)
     * to bottom-light (0.081) vertical lyrics gradient.
     */
    static SpotifyColors pickSpotify(Bitmap artwork, String fallbackKey) {
        if (artwork == null || artwork.isRecycled() || artwork.getWidth() <= 0 || artwork.getHeight() <= 0) {
            return fallbackSpotifyFor(fallbackKey);
        }
        Bitmap source = artwork;
        try {
            int longest = Math.max(artwork.getWidth(), artwork.getHeight());
            if (longest > 128) {
                float scale = 128f / longest;
                int scaledWidth = Math.max(1, Math.round(artwork.getWidth() * scale));
                int scaledHeight = Math.max(1, Math.round(artwork.getHeight() * scale));
                source = Bitmap.createScaledBitmap(artwork, scaledWidth, scaledHeight, true);
            }
            androidx.palette.graphics.Palette palette = androidx.palette.graphics.Palette.from(source)
                    .maximumColorCount(24)
                    .clearFilters()
                    .generate();
            java.util.List<androidx.palette.graphics.Palette.Swatch> swatches = palette.getSwatches();
            if (swatches == null || swatches.isEmpty()) {
                return fallbackSpotifyFor(fallbackKey);
            }
            androidx.palette.graphics.Palette.Swatch bestSwatch = null;
            double bestScore = -1d;
            androidx.palette.graphics.Palette.Swatch mostPopulous = null;
            int maxPop = -1;
            float[] hsl = new float[3];
            for (androidx.palette.graphics.Palette.Swatch swatch : swatches) {
                int pop = swatch.getPopulation();
                if (pop > maxPop) {
                    maxPop = pop;
                    mostPopulous = swatch;
                }
                rgbToHsl(swatch.getRgb(), hsl);
                float sat = hsl[1];
                float light = hsl[2];
                if (light < 0.06f || light > 0.94f) {
                    continue;
                }
                // Population dominates so muted covers keep their true main hue instead of chasing
                // tiny bright accents, while large chromatic borders (e.g. yellow frames) still win.
                double chromaWeight = 0.65d + 0.80d * sat;
                double lightnessWeight = light > 0.86f ? 0.80d : 1.0d;
                double score = Math.pow(pop, 0.88d) * chromaWeight * lightnessWeight;
                if (score > bestScore) {
                    bestScore = score;
                    bestSwatch = swatch;
                }
            }
            androidx.palette.graphics.Palette.Swatch chosen = bestSwatch != null ? bestSwatch : mostPopulous;
            if (chosen == null) {
                return fallbackSpotifyFor(fallbackKey);
            }
            return spotifyColorsFromBase(chosen.getRgb());
        } catch (Throwable unavailable) {
            return fallbackSpotifyFor(fallbackKey);
        } finally {
            if (source != artwork && source != null && !source.isRecycled()) {
                source.recycle();
            }
        }
    }

    static SpotifyColors spotifyColorsFromBase(int rgb) {
        float[] hsl = new float[3];
        rgbToHsl(rgb, hsl);
        float hue = hsl[0];
        float sat = clampValue(hsl[1], 0f, 0.82f);
        if (sat < 0.04f) {
            return new SpotifyColors(Color.rgb(58, 58, 62), Color.rgb(54, 54, 58), Color.rgb(74, 74, 80));
        }
        int cardColor = colorWithTargetLuminance(hue, sat, 0.062d);
        int topColor = colorWithTargetLuminance(hue, sat, 0.052d);
        int bottomColor = colorWithTargetLuminance(hue, sat * 0.88f, 0.081d);
        return new SpotifyColors(cardColor, topColor, bottomColor);
    }

    private static int colorWithTargetLuminance(float hue, float sat, double targetLuminance) {
        float low = 0.02f;
        float high = 0.85f;
        int best = hslToRgb(hue, sat, 0.20f);
        for (int step = 0; step < 14; step++) {
            float mid = (low + high) * 0.5f;
            int candidate = hslToRgb(hue, sat, mid);
            double lum = luminance(candidate);
            best = candidate;
            if (lum < targetLuminance) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return best | 0xFF000000;
    }

    static SpotifyColors fallbackSpotifyFor(String key) {
        String value = key == null ? "" : key;
        int hash = 0;
        for (int index = 0; index < value.length(); index++) {
            hash = (hash * 31 + value.charAt(index)) & 0x7fffffff;
        }
        float hue = hash % 360;
        return spotifyColorsFromBase(hslToRgb(hue, 0.65f, 0.45f));
    }

    private static int capLuminance(int color, float maxLuminance) {
        int out = color;
        double current = luminance(out);
        float step = 0f;
        while (current > maxLuminance && step < 0.8f) {
            step += 0.04f;
            out = blend(color, Color.BLACK, step);
            current = luminance(out);
        }
        return out | 0xFF000000;
    }

    private static void rgbToHsl(int rgb, float[] out) {
        float r = Color.red(rgb) / 255f;
        float g = Color.green(rgb) / 255f;
        float b = Color.blue(rgb) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float l = (max + min) * 0.5f;
        float h;
        float s;
        if (delta == 0f) {
            h = 0f;
            s = 0f;
        } else {
            s = delta / (1f - Math.abs(2f * l - 1f));
            if (max == r) {
                h = ((g - b) / delta) % 6f;
            } else if (max == g) {
                h = ((b - r) / delta) + 2f;
            } else {
                h = ((r - g) / delta) + 4f;
            }
            h *= 60f;
            if (h < 0f) h += 360f;
        }
        out[0] = h;
        out[1] = clampValue(s, 0f, 1f);
        out[2] = clampValue(l, 0f, 1f);
    }

    private static int hslToRgb(float h, float s, float l) {
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float x = c * (1f - Math.abs(((h / 60f) % 2f) - 1f));
        float m = l - c * 0.5f;
        float r;
        float g;
        float b;
        if (h < 60f) {
            r = c; g = x; b = 0f;
        } else if (h < 120f) {
            r = x; g = c; b = 0f;
        } else if (h < 180f) {
            r = 0f; g = c; b = x;
        } else if (h < 240f) {
            r = 0f; g = x; b = c;
        } else if (h < 300f) {
            r = x; g = 0f; b = c;
        } else {
            r = c; g = 0f; b = x;
        }
        return Color.rgb(
                clamp(Math.round((r + m) * 255f)),
                clamp(Math.round((g + m) * 255f)),
                clamp(Math.round((b + m) * 255f))
        );
    }

    /**
     * Darkens the colour, keeping its hue, until white text has about a 5.5:1 contrast — the same
     * luminance ceiling the reference uses for its tint.
     */
    static int readableUnderWhite(int color) {
        int out = color;
        double current = luminance(out);
        float step = 0f;
        while (current > MAX_TINT_LUMINANCE && step < 0.8f) {
            step += 0.05f;
            out = blend(color, Color.BLACK, step);
            current = luminance(out);
        }
        return out | 0xFF000000;
    }

    private static int blend(int from, int to, float fraction) {
        float t = Math.max(0f, Math.min(1f, fraction));
        int red = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t);
        int green = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t);
        int blue = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
        return Color.argb(255, clamp(red), clamp(green), clamp(blue));
    }

    /** Keeps the hue, makes the colour saturated enough to read as a colour, and dark enough for text. */
    static int readable(int red, int green, int blue) {
        float[] hsv = new float[3];
        Color.colorToHSV(Color.rgb(clamp(red), clamp(green), clamp(blue)), hsv);
        hsv[1] = clampValue(hsv[1], MIN_SATURATION, MAX_SATURATION);
        hsv[2] = clampValue(hsv[2], MIN_VALUE, MAX_VALUE);
        return Color.HSVToColor(hsv);
    }

    /**
     * A track without artwork still needs a colour, and it must not change while the song plays: the
     * hue comes from the track key, the brightness from the readable band.
     */
    static int fallbackFor(String key) {
        String value = key == null ? "" : key;
        int hash = 0;
        for (int index = 0; index < value.length(); index++) {
            hash = (hash * 31 + value.charAt(index)) & 0x7fffffff;
        }
        float hue = hash % 360;
        return Color.HSVToColor(new float[]{hue, 0.32f, 0.26f});
    }

    /** Relative luminance of a colour, used to keep lyrics readable on the picked background. */
    static double luminance(int color) {
        return 0.2126d * channel(Color.red(color))
                + 0.7152d * channel(Color.green(color))
                + 0.0722d * channel(Color.blue(color));
    }

    static double contrastRatio(int foreground, int background) {
        double lighter = Math.max(luminance(foreground), luminance(background));
        double darker = Math.min(luminance(foreground), luminance(background));
        return (lighter + 0.05d) / (darker + 0.05d);
    }

    private static double channel(int value) {
        double normalized = value / 255d;
        return normalized <= 0.03928d ? normalized / 12.92d : Math.pow((normalized + 0.055d) / 1.055d, 2.4d);
    }

    private static float clampValue(float value, float minimum, float maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
