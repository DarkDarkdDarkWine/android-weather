package cn.local.skybook;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.ScrollView;

/** A pull must start at the top and win the first drag against horizontal charts. */
final class PullScrollView extends ScrollView {
    private enum Gesture { NORMAL, UNDECIDED, HORIZONTAL, PULL, DONE }
    private Gesture gesture = Gesture.NORMAL;
    private final Runnable refresh;
    private final int slop, accent, muted;
    private final float dp, threshold;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float downX, downY, offset;
    private ValueAnimator rebound;

    PullScrollView(MainActivity activity, Runnable onRefresh) {
        super(activity);
        refresh = onRefresh;
        slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        dp = getResources().getDisplayMetrics().density;
        threshold = 52 * dp;
        accent = activity.ac;
        muted = activity.sub;
        pen.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics()));
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeWidth(1.6f * dp);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (gesture == Gesture.HORIZONTAL && event.getActionMasked() == MotionEvent.ACTION_MOVE) return false;
        return super.onInterceptTouchEvent(event);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && rebound == null) {
            downX = event.getX();
            downY = event.getY();
            gesture = getScrollY() == 0 ? Gesture.UNDECIDED : Gesture.NORMAL;
        }
        if (gesture == Gesture.DONE) return true;
        if (gesture == Gesture.UNDECIDED) {
            if (event.getPointerCount() > 1) gesture = Gesture.NORMAL;
            else if (action == MotionEvent.ACTION_MOVE) {
                float dx = Math.abs(event.getX() - downX), dy = event.getY() - downY;
                if (Math.max(dx, Math.abs(dy)) > slop) {
                    if (dx >= Math.abs(dy)) gesture = Gesture.HORIZONTAL;
                    else if (dy < 0 || getScrollY() != 0) gesture = Gesture.NORMAL;
                    else {
                        // The original DOWN may belong to a clickable child or to ScrollView itself.
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        gesture = Gesture.PULL;
                    }
                }
            }
        }
        if (gesture != Gesture.PULL) return super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_CANCEL || event.getPointerCount() > 1) {
            release(false);
        } else {
            float drag = Math.max(0, event.getY() - downY - slop) * .52f;
            offset = Math.min(drag, threshold) + Math.min(28 * dp, Math.max(0, drag - threshold) * .3f);
            invalidate();
            if (action == MotionEvent.ACTION_UP) release(offset >= threshold);
        }
        return true;
    }

    private void release(boolean commit) {
        gesture = Gesture.DONE;
        rebound = ValueAnimator.ofFloat(offset, 0);
        rebound.setDuration(170);
        rebound.setInterpolator(new DecelerateInterpolator());
        rebound.addUpdateListener(animation -> {
            offset = (float) animation.getAnimatedValue();
            invalidate();
        });
        rebound.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                rebound = null;
                if (commit && isAttachedToWindow()) refresh.run();
            }
        });
        rebound.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (rebound != null) {
            rebound.removeAllListeners();
            rebound.cancel();
            rebound = null;
        }
        offset = 0;
        super.onDetachedFromWindow();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (offset == 0) { super.dispatchDraw(canvas); return; }
        boolean ready = offset >= threshold;
        String hint = ready ? "松开刷新" : "下拉刷新";
        float x = (getWidth() - pen.measureText(hint)) * .5f + 10 * dp;
        float y = offset * .5f;
        pen.setColor(ready ? accent : muted);
        pen.setAlpha((int) (255 * Math.min(1, offset / threshold * 1.5f)));
        canvas.save();
        canvas.clipRect(0, 0, getWidth(), offset);
        canvas.drawText(hint, x, y - (pen.ascent() + pen.descent()) * .5f, pen);
        canvas.translate(x - 14 * dp, y);
        canvas.scale(dp, dp);
        canvas.rotate(180 * Math.max(0, Math.min(1, (offset / threshold - .7f) / .3f)));
        canvas.drawLine(0, -6, 0, 6, pen);
        canvas.drawLine(-4, 2, 0, 6, pen);
        canvas.drawLine(4, 2, 0, 6, pen);
        canvas.restore();
        canvas.save();
        canvas.translate(0, offset);
        super.dispatchDraw(canvas);
        canvas.restore();
    }
}
