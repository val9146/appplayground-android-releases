package space.appplayground.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * PB-274: one swipeable settlement card. The card follows the finger
 * horizontally over a coloured reveal (right = Archive amber / Restore green,
 * left = Delete red). Past the threshold (35% of the width, max 160dp) or on
 * a quick fling the action commits; otherwise the card snaps back.
 * Direction lock: a move only becomes a swipe once it is clearly horizontal
 * (|dx| > touch slop and |dx| > 1.2 |dy|); vertical moves are left to the
 * enclosing ScrollView, so page scrolling keeps working.
 */
public final class SettleSwipeRow extends FrameLayout {
    public interface Listener {
        /** right = Archive / Restore, left = Delete. */
        void onSwipe(boolean right);
    }

    public static final int ARCHIVE_COLOR = 0xFFC77700;
    public static final int RESTORE_COLOR = 0xFF0A8A5F;
    public static final int DELETE_COLOR = 0xFFC62F42;

    private final View card;
    private final FrameLayout reveal;
    private final GradientDrawable revealBg;
    private final TextView rightLabel; // shown on the left while swiping right
    private final TextView leftLabel;  // shown on the right while swiping left
    private final int rightColor;
    private final int slop;
    private final float maxThreshold;
    private final float minFling;
    private final Listener listener;
    private VelocityTracker vt;
    private float downX, downY;
    private boolean dragging, armed, done;

    public SettleSwipeRow(Context ctx, View card, String rightText, int rightColor, Listener listener) {
        this(ctx, card, rightText, rightColor, listener, 12);
    }

    /** PB-314 v2.6.8: {@code revealRadiusDp} 0 for the flat compact ledger rows. */
    public SettleSwipeRow(Context ctx, View card, String rightText, int rightColor, Listener listener, int revealRadiusDp) {
        super(ctx);
        this.card = card;
        this.rightColor = rightColor;
        this.listener = listener;
        ViewConfiguration vc = ViewConfiguration.get(ctx);
        slop = vc.getScaledTouchSlop();
        minFling = Math.max(vc.getScaledMinimumFlingVelocity() * 4f, UiKit.dp(ctx, 900));
        maxThreshold = UiKit.dp(ctx, 160);

        reveal = new FrameLayout(ctx);
        revealBg = UiKit.roundRect(rightColor, Color.TRANSPARENT, 0, UiKit.dp(ctx, revealRadiusDp));
        reveal.setBackground(revealBg);
        reveal.setVisibility(INVISIBLE);
        rightLabel = label(ctx, "\u2192  " + rightText, Gravity.START | Gravity.CENTER_VERTICAL);
        leftLabel = label(ctx, "Delete  \u2190", Gravity.END | Gravity.CENTER_VERTICAL);
        reveal.addView(rightLabel, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL));
        reveal.addView(leftLabel, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL));
        reveal.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        addView(reveal, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(card, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private static TextView label(Context ctx, String text, int gravity) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(gravity);
        int p = UiKit.dp(ctx, 22);
        t.setPadding(p, 0, p, 0);
        t.setVisibility(INVISIBLE);
        return t;
    }

    private float threshold() {
        return Math.min(getWidth() * 0.35f, maxThreshold);
    }

    private void track(MotionEvent ev) {
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(ev);
    }

    private void releaseTracker() {
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
    }

    /** Starts a drag once the move is clearly horizontal. */
    private boolean maybeStart(MotionEvent ev) {
        float dx = ev.getX() - downX, dy = ev.getY() - downY;
        if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
            dragging = true;
            ViewParent p = getParent();
            if (p != null) p.requestDisallowInterceptTouchEvent(true);
            card.animate().cancel();
            return true;
        }
        return false;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (done) return true;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                releaseTracker();
                track(ev);
                return false;
            case MotionEvent.ACTION_MOVE:
                track(ev);
                return !dragging && maybeStart(ev);
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                releaseTracker();
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (done) return true;
        track(ev);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && !maybeStart(ev)) return true;
                move(ev.getX() - downX);
                return true;
            case MotionEvent.ACTION_UP: {
                if (!dragging) {
                    releaseTracker();
                    return true;
                }
                float dx = ev.getX() - downX, vx = 0;
                if (vt != null) {
                    vt.computeCurrentVelocity(1000);
                    vx = vt.getXVelocity();
                }
                releaseTracker();
                finish(dx, vx);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseTracker();
                if (dragging) settle();
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    private void move(float dx) {
        card.setTranslationX(dx);
        boolean right = dx > 0;
        reveal.setVisibility(dx == 0 ? INVISIBLE : VISIBLE);
        revealBg.setColor(right ? rightColor : DELETE_COLOR);
        rightLabel.setVisibility(right ? VISIBLE : INVISIBLE);
        leftLabel.setVisibility(!right && dx != 0 ? VISIBLE : INVISIBLE);
        boolean nowArmed = Math.abs(dx) >= threshold();
        if (nowArmed != armed) {
            armed = nowArmed;
            if (armed) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            TextView l = right ? rightLabel : leftLabel;
            l.animate().scaleX(armed ? 1.15f : 1f).scaleY(armed ? 1.15f : 1f).setDuration(110).start();
        }
        reveal.setAlpha(armed ? 1f : 0.78f);
    }

    private void finish(float dx, float vx) {
        dragging = false;
        boolean fling = Math.abs(vx) >= minFling && Math.signum(vx) == Math.signum(dx)
                && Math.abs(dx) > UiKit.dp(getContext(), 48);
        if (Math.abs(dx) < threshold() && !fling) {
            settle();
            return;
        }
        done = true;
        final boolean right = dx > 0;
        move(right ? threshold() + 1 : -threshold() - 1);
        card.animate().translationX(right ? getWidth() : -getWidth()).setDuration(170)
                .withEndAction(() -> {
                    if (listener != null) listener.onSwipe(right);
                }).start();
    }

    /** Snap back. */
    private void settle() {
        armed = false;
        card.animate().translationX(0).setDuration(190).withEndAction(() -> {
            reveal.setVisibility(INVISIBLE);
            rightLabel.setVisibility(INVISIBLE);
            leftLabel.setVisibility(INVISIBLE);
            rightLabel.setScaleX(1f);
            rightLabel.setScaleY(1f);
            leftLabel.setScaleX(1f);
            leftLabel.setScaleY(1f);
        }).start();
    }
}
