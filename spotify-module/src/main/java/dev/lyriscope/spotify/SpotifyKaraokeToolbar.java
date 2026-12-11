package dev.lyriscope.spotify;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.function.Function;

/**
 * The sing-along control, drawn as the same pill as the translation toggle beside it.
 *
 * <p>When sing-along becomes active, the pill smoothly elongates and splits to reveal a compact
 * Spotify-style vocal-volume speaker pill on its right: tapping the main pill enters or exits
 * sing-along, while tapping the mini speaker toggles native vocal volume between low and high.
 *
 * <p>Owned and packaged only by the Spotify module.</p>
 */
final class SpotifyKaraokeToolbar extends LinearLayout {
    private static final int ACCENT = 0xff1ed760;
    private static final int PILL_BG = 0x22ffffff;
    private static final int ACTIVE_BG = 0x331ed760;
    private static final int ICON_ACTIVE = 0xf0ffffff;
    private static final long SPLIT_OPEN_MS = 340L;
    private static final long SPLIT_CLOSE_MS = 240L;
    private static final long WAVE_ANIM_MS = 220L;

    private final SpotifyKaraokeController controller;
    /** Looks up sing_along.* text in the app's UI language. */
    private final Function<String, String> text;
    private final TextView pill;
    private final SpeakerPillView speakerButton;
    private final GradientDrawable pillFill = new GradientDrawable();
    private final GradientDrawable pillMask = new GradientDrawable();
    private final GradientDrawable speakerFill = new GradientDrawable();
    private final GradientDrawable speakerMask = new GradientDrawable();

    private SpotifyKaraokeController.State state = SpotifyKaraokeController.State.OFF;
    private boolean available;
    private String reason = "WAITING";
    private String lastError = "";
    private Runnable onLongPress;

    private boolean splitExpanded;
    private float splitProgress;
    private ValueAnimator splitAnimator;

    SpotifyKaraokeToolbar(Context context, SpotifyKaraokeController controller, Function<String, String> text) {
        super(context);
        this.controller = controller;
        this.text = text;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setClipChildren(false);
        setClipToPadding(false);
        setTag("ivLyricsKaraokeToolbar");

        pill = new TextView(context);
        pill.setTag("ivLyricsKaraokeToggle");
        pill.setTextSize(11f);
        pill.setTypeface(pill.getTypeface(), Typeface.BOLD);
        pill.setTextColor(0xe8ffffff);
        pill.setPadding(dp(10), dp(5), dp(10), dp(5));
        pill.setGravity(Gravity.CENTER);
        pill.setSingleLine(true);
        pill.setIncludeFontPadding(true);
        pill.setBackground(buildRipple(pillFill, pillMask, PILL_BG, dp(11)));
        pill.setText(text.apply("sing_along.button"));
        addView(pill, new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        speakerButton = new SpeakerPillView(context);
        speakerButton.setTag("ivLyricsKaraokeVolume");
        speakerButton.setBackground(buildRipple(speakerFill, speakerMask, ACTIVE_BG, dp(11)));
        speakerButton.setVisibility(GONE);
        LinearLayout.LayoutParams speakerParams = new LinearLayout.LayoutParams(0, dp(26));
        speakerParams.leftMargin = 0;
        addView(speakerButton, speakerParams);

        pill.setOnClickListener(view -> {
            if (!controller.visible()) {
                return;
            }
            if (!available && state != SpotifyKaraokeController.State.LOW
                    && state != SpotifyKaraokeController.State.HIGH
                    && state != SpotifyKaraokeController.State.LOADING
                    && state != SpotifyKaraokeController.State.ERROR) {
                Toast.makeText(context, reasonText(reason), Toast.LENGTH_SHORT).show();
                return;
            }
            controller.toggle();
        });
        pill.setOnLongClickListener(view -> {
            if (onLongPress == null) {
                return false;
            }
            onLongPress.run();
            return true;
        });

        speakerButton.setOnClickListener(view -> {
            if (state != SpotifyKaraokeController.State.LOW
                    && state != SpotifyKaraokeController.State.HIGH) {
                return;
            }
            speakerButton.playTapPulse();
            controller.changeVolume();
        });

        render(state, false, "WAITING");
    }

    /** Long press opens the per-song settings, the same sheet the title uses. */
    void setOnLongPressListener(Runnable action) {
        onLongPress = action;
    }

    void render(SpotifyKaraokeController.State next, boolean canEnable, String detail) {
        state = next;
        available = canEnable;
        reason = detail;
        if (!controller.visible()) {
            // No sing-along for this track or account: gone, without leaving a gap in the row.
            setSplitExpanded(false, false);
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        boolean enabled = next == SpotifyKaraokeController.State.LOW
                || next == SpotifyKaraokeController.State.HIGH;
        boolean waiting = next == SpotifyKaraokeController.State.LOADING
                || next == SpotifyKaraokeController.State.STOPPING;
        pill.setTextColor(enabled ? ACCENT : 0xe8ffffff);
        pillFill.setColor(enabled ? ACTIVE_BG : PILL_BG);
        pill.setAlpha(waiting ? 0.6f : (canEnable || enabled ? 1f : 0.45f));
        pill.setEnabled(next != SpotifyKaraokeController.State.STOPPING);

        String label = next == SpotifyKaraokeController.State.LOW ? "sing_along.state_low"
                : next == SpotifyKaraokeController.State.HIGH ? "sing_along.state_high"
                : next == SpotifyKaraokeController.State.LOADING ? "sing_along.cancel"
                : next == SpotifyKaraokeController.State.STOPPING ? "sing_along.stopping"
                : "sing_along.state_off";
        String description = text.apply("sing_along.button") + " - " + text.apply(label);
        if (!canEnable && !enabled && !waiting && detail != null && !detail.isEmpty()) {
            description += ": " + reasonText(detail);
        }
        pill.setContentDescription(description);
        pill.setTooltipText(description);

        if (enabled) {
            boolean high = next == SpotifyKaraokeController.State.HIGH;
            speakerButton.setHighVolume(high, splitExpanded);
            String speakerDesc = text.apply(high ? "sing_along.state_high" : "sing_along.state_low");
            speakerButton.setContentDescription(speakerDesc);
            speakerButton.setTooltipText(speakerDesc);
        }
        setSplitExpanded(enabled, isAttachedToWindow());

        if (next == SpotifyKaraokeController.State.ERROR && !detail.equals(lastError)) {
            lastError = detail;
            Toast.makeText(getContext(), reasonText(detail), Toast.LENGTH_LONG).show();
        } else if (next != SpotifyKaraokeController.State.ERROR) {
            lastError = "";
        }
    }

    private void setSplitExpanded(boolean expanded, boolean animate) {
        if (splitExpanded == expanded && (splitAnimator == null || !splitAnimator.isRunning())) {
            applySplitProgress(expanded ? 1f : 0f);
            return;
        }
        splitExpanded = expanded;
        if (splitAnimator != null) {
            splitAnimator.cancel();
            splitAnimator = null;
        }
        float target = expanded ? 1f : 0f;
        if (!animate) {
            applySplitProgress(target);
            return;
        }
        if (expanded && speakerButton.getVisibility() != VISIBLE) {
            speakerButton.setVisibility(VISIBLE);
        }
        ValueAnimator animator = ValueAnimator.ofFloat(splitProgress, target);
        animator.setDuration(expanded ? SPLIT_OPEN_MS : SPLIT_CLOSE_MS);
        animator.setInterpolator(expanded
                ? new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f)
                : new PathInterpolator(0.4f, 0.0f, 0.2f, 1.0f));
        animator.addUpdateListener(anim -> applySplitProgress((Float) anim.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (splitAnimator == animation) splitAnimator = null;
                applySplitProgress(splitExpanded ? 1f : 0f);
            }
        });
        splitAnimator = animator;
        animator.start();
    }

    private void applySplitProgress(float progress) {
        splitProgress = Math.max(0f, Math.min(1f, progress));
        float rFull = dp(11);
        if (splitProgress <= 0.001f && !splitExpanded) {
            setCornerRadii(pillFill, pillMask, rFull, rFull, rFull, rFull);
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) speakerButton.getLayoutParams();
            if (params.width != 0 || params.leftMargin != 0) {
                params.width = 0;
                params.leftMargin = 0;
                speakerButton.setLayoutParams(params);
            }
            speakerButton.setAlpha(0f);
            speakerButton.setScaleX(0.78f);
            speakerButton.setScaleY(0.78f);
            speakerButton.setTranslationX(0f);
            speakerButton.setVisibility(GONE);
            return;
        }
        if (speakerButton.getVisibility() != VISIBLE) {
            speakerButton.setVisibility(VISIBLE);
        }
        // Elongate seamlessly first (0..0.35), then detach and round both facing edges (0.22..1.0).
        float gapT = Math.max(0f, Math.min(1f, (splitProgress - 0.18f) / 0.82f));
        float joinPinch = (float) Math.sin(Math.min(1f, splitProgress / 0.55f) * Math.PI);
        float innerRadius = rFull - dp(6.5f) * joinPinch * (1f - gapT * 0.7f);
        setCornerRadii(pillFill, pillMask, rFull, innerRadius, innerRadius, rFull);
        setCornerRadii(speakerFill, speakerMask, innerRadius, rFull, rFull, innerRadius);

        int targetHeight = pill.getMeasuredHeight() > 0 ? pill.getMeasuredHeight() : dp(26);
        int targetWidth = Math.max(dp(30), targetHeight + dp(4));
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) speakerButton.getLayoutParams();
        int nextWidth = Math.max(1, Math.round(targetWidth * splitProgress));
        int nextMargin = Math.round(dp(6) * gapT);
        if (params.width != nextWidth || params.height != targetHeight || params.leftMargin != nextMargin) {
            params.width = nextWidth;
            params.height = targetHeight;
            params.leftMargin = nextMargin;
            speakerButton.setLayoutParams(params);
        }
        float alpha = Math.max(0f, Math.min(1f, (splitProgress - 0.14f) / 0.86f));
        float scale = 0.78f + 0.22f * splitProgress;
        speakerButton.setAlpha(alpha);
        speakerButton.setScaleX(scale);
        speakerButton.setScaleY(scale);
        speakerButton.setTranslationX(-dp(5) * (1f - splitProgress));
    }

    @Override protected void onDetachedFromWindow() {
        if (splitAnimator != null) {
            splitAnimator.cancel();
            splitAnimator = null;
        }
        speakerButton.cancelAnimations();
        super.onDetachedFromWindow();
    }

    /**
     * The pill is persistent now, so this only re-asserts visibility. Kept because the page calls it
     * on resume and on touch.
     */
    void revealTemporarily() {
        if (controller.visible() && getVisibility() != VISIBLE) {
            setVisibility(VISIBLE);
        }
    }

    private String reasonText(String value) {
        String key;
        switch (value == null ? "" : value) {
            case "NO_TRACK": key = "sing_along.no_track"; break;
            case "REMOTE": key = "sing_along.remote"; break;
            case "OFFLINE": key = "sing_along.offline"; break;
            case "LOW_QUALITY": key = "sing_along.quality"; break;
            case "UNSUPPORTED": key = "sing_along.version"; break;
            case "UNSUPPORTED_TRACK": key = "sing_along.unsupported_track"; break;
            case "UNSUPPORTED_ACCOUNT": key = "sing_along.unsupported_account"; break;
            case "MASK_ERROR": key = "sing_along.mask_error"; break;
            case "TIMEOUT": key = "sing_along.timeout"; break;
            case "RESET_FAILED": key = "sing_along.reset_failed"; break;
            case "SERVICE_ERROR": key = "sing_along.error"; break;
            default: key = "sing_along.waiting";
        }
        return text.apply(key);
    }

    private static RippleDrawable buildRipple(GradientDrawable fill, GradientDrawable mask, int color, float radius) {
        fill.setColor(color);
        fill.setCornerRadius(radius);
        mask.setColor(0xffffffff);
        mask.setCornerRadius(radius);
        return new RippleDrawable(ColorStateList.valueOf(0x28ffffff), fill, mask);
    }

    private static void setCornerRadii(GradientDrawable fill, GradientDrawable mask,
                                       float tl, float tr, float br, float bl) {
        float[] radii = new float[]{tl, tl, tr, tr, br, br, bl, bl};
        fill.setCornerRadii(radii);
        mask.setCornerRadii(radii);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** Compact Spotify-style outline speaker icon that animates between low (0 waves) and high (2 waves). */
    private static final class SpeakerPillView extends View {
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path conePath = new Path();
        private final RectF waveArc = new RectF();
        private boolean highVolume;
        private float waveProgress;
        private ValueAnimator waveAnimator;

        SpeakerPillView(Context context) {
            super(context);
            setClickable(true);
            setFocusable(true);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setColor(ICON_ACTIVE);
        }

        void setHighVolume(boolean high, boolean animate) {
            if (highVolume == high && (waveAnimator == null || !waveAnimator.isRunning())) {
                waveProgress = high ? 1f : 0f;
                invalidate();
                return;
            }
            highVolume = high;
            if (waveAnimator != null) {
                waveAnimator.cancel();
                waveAnimator = null;
            }
            float target = high ? 1f : 0f;
            if (!animate) {
                waveProgress = target;
                invalidate();
                return;
            }
            ValueAnimator animator = ValueAnimator.ofFloat(waveProgress, target);
            animator.setDuration(WAVE_ANIM_MS);
            animator.setInterpolator(new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f));
            animator.addUpdateListener(anim -> {
                waveProgress = (Float) anim.getAnimatedValue();
                invalidate();
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    if (waveAnimator == animation) waveAnimator = null;
                }
            });
            waveAnimator = animator;
            animator.start();
        }

        void playTapPulse() {
            animate().cancel();
            setScaleX(0.88f);
            setScaleY(0.88f);
            animate().scaleX(1f).scaleY(1f).setDuration(180L)
                    .setInterpolator(new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f))
                    .start();
        }

        void cancelAnimations() {
            if (waveAnimator != null) {
                waveAnimator.cancel();
                waveAnimator = null;
            }
            animate().cancel();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;

            float d = getResources().getDisplayMetrics().density;
            float s = Math.min(w * 0.56f, h * 0.58f);
            strokePaint.setStrokeWidth(Math.max(1.35f * d, s * 0.105f));

            // Keep the icon optically centred whether waves are hidden (LOW) or visible (HIGH).
            float cx = w * 0.5f - s * 0.14f * waveProgress;
            float cy = h * 0.5f;

            // Outline speaker silhouette matching Spotify's SingAlong speaker icon.
            float left = cx - s * 0.36f;
            float neckX = cx - s * 0.08f;
            float mouthX = cx + s * 0.24f;
            float backHalfH = s * 0.19f;
            float mouthHalfH = s * 0.42f;
            float r = s * 0.07f;

            conePath.reset();
            conePath.moveTo(left + r, cy - backHalfH);
            conePath.lineTo(neckX, cy - backHalfH);
            conePath.lineTo(mouthX - r, cy - mouthHalfH);
            conePath.quadTo(mouthX, cy - mouthHalfH - r * 0.35f, mouthX, cy - mouthHalfH + r);
            conePath.lineTo(mouthX, cy + mouthHalfH - r);
            conePath.quadTo(mouthX, cy + mouthHalfH + r * 0.35f, mouthX - r, cy + mouthHalfH);
            conePath.lineTo(neckX, cy + backHalfH);
            conePath.lineTo(left + r, cy + backHalfH);
            conePath.quadTo(left, cy + backHalfH, left, cy + backHalfH - r);
            conePath.lineTo(left, cy - backHalfH + r);
            conePath.quadTo(left, cy - backHalfH, left + r, cy - backHalfH);
            conePath.close();

            strokePaint.setAlpha(240);
            canvas.drawPath(conePath, strokePaint);

            // Inner and outer curved sound waves animate smoothly in for HIGH vocals.
            if (waveProgress > 0.01f) {
                float innerT = Math.max(0f, Math.min(1f, waveProgress * 1.35f));
                float outerT = Math.max(0f, Math.min(1f, (waveProgress - 0.22f) / 0.78f));
                float originX = mouthX - s * 0.04f;
                if (innerT > 0.01f) {
                    float rad1 = s * (0.24f + 0.04f * innerT);
                    waveArc.set(originX - rad1, cy - rad1, originX + rad1, cy + rad1);
                    strokePaint.setAlpha(Math.round(235 * innerT));
                    canvas.drawArc(waveArc, -40f, 80f, false, strokePaint);
                }
                if (outerT > 0.01f) {
                    float rad2 = s * (0.43f + 0.05f * outerT);
                    waveArc.set(originX - rad2, cy - rad2, originX + rad2, cy + rad2);
                    strokePaint.setAlpha(Math.round(230 * outerT));
                    canvas.drawArc(waveArc, -46f, 92f, false, strokePaint);
                }
            }
        }
    }
}
