package org.aevora.pocket;

import android.content.Context;
import android.view.View;
import android.widget.ScrollView;

/** Follows new text when the reader is at the end and preserves the viewport otherwise. */
final class ChatTranscript extends ScrollView {
    private final int endTolerance;
    private View latestButton;
    private int lastLayoutEnd;
    private boolean laidOut;
    private boolean hasReply;
    private boolean jumpToEnd;
    private Integer restoredPosition;

    ChatTranscript(Context context, int endTolerance) {
        super(context);
        this.endTolerance = endTolerance;
    }

    void setLatestButton(View button) {
        latestButton = button;
        updateLatestButton();
    }

    boolean isNearEnd() {
        return scrollEnd() - getScrollY() <= endTolerance;
    }

    void setHasReply(boolean available) {
        if (hasReply == available) return;
        hasReply = available;
        updateLatestButton();
    }

    void showLatest() {
        restoredPosition = null;
        jumpToEnd = true;
        requestLayout();
    }

    void restorePosition(int position) {
        restoredPosition = position;
        jumpToEnd = false;
        requestLayout();
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int prior = restoredPosition == null ? getScrollY() : restoredPosition;
        boolean follow = jumpToEnd || (laidOut && restoredPosition == null && lastLayoutEnd - prior <= endTolerance);
        jumpToEnd = false;
        restoredPosition = null;
        super.onLayout(changed, left, top, right, bottom);
        lastLayoutEnd = scrollEnd();
        laidOut = true;
        scrollTo(0, follow ? lastLayoutEnd : prior);
        updateLatestButton();
    }

    @Override protected void onScrollChanged(int left, int top, int oldLeft, int oldTop) {
        super.onScrollChanged(left, top, oldLeft, oldTop);
        updateLatestButton();
    }

    private int scrollEnd() {
        if (getChildCount() == 0) return 0;
        return Math.max(0, getChildAt(0).getHeight() + getPaddingTop() + getPaddingBottom() - getHeight());
    }

    private void updateLatestButton() {
        if (latestButton == null) return;
        int visibility = hasReply && !isNearEnd() ? View.VISIBLE : View.GONE;
        if (latestButton.getVisibility() != visibility) latestButton.setVisibility(visibility);
    }
}
