package org.aevora.pocket;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/** Lays children out left to right (mirrored for right-to-left) and wraps onto new rows instead of scrolling. */
final class FlowRow extends ViewGroup {
    private final int gap;
    private int[] rows = new int[0];
    private int[] rowHeights = new int[0];

    FlowRow(Context context, int gap) {
        super(context);
        this.gap = gap;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int available = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) available = Integer.MAX_VALUE / 2;
        List<View> shown = shownChildren();
        int[] widths = new int[shown.size()];
        int childWidth = MeasureSpec.makeMeasureSpec(Math.max(available, 0), MeasureSpec.AT_MOST);
        for (int i = 0; i < widths.length; i++) {
            View child = shown.get(i);
            LayoutParams params = child.getLayoutParams();
            child.measure(getChildMeasureSpec(childWidth, 0, params.width),
                getChildMeasureSpec(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), 0, params.height));
            widths[i] = child.getMeasuredWidth();
        }
        rows = FlowBreaks.rows(widths, available, gap);
        rowHeights = new int[FlowBreaks.rowCount(rows)];
        int widest = 0, line = 0;
        for (int i = 0; i < widths.length; i++) {
            if (i > 0 && rows[i] != rows[i - 1]) line = 0;
            line += (line == 0 ? 0 : gap) + Math.min(widths[i], available);
            widest = Math.max(widest, line);
            rowHeights[rows[i]] = Math.max(rowHeights[rows[i]], shown.get(i).getMeasuredHeight());
        }
        int height = getPaddingTop() + getPaddingBottom();
        for (int r = 0; r < rowHeights.length; r++) height += rowHeights[r] + (r == 0 ? 0 : gap);
        setMeasuredDimension(resolveSize(widest + getPaddingLeft() + getPaddingRight(), widthSpec),
            resolveSize(height, heightSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        List<View> shown = shownChildren();
        if (shown.size() != rows.length) return;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int width = right - left, available = width - getPaddingLeft() - getPaddingRight();
        int x = 0, y = getPaddingTop();
        for (int i = 0; i < shown.size(); i++) {
            if (i > 0 && rows[i] != rows[i - 1]) { y += rowHeights[rows[i - 1]] + gap; x = 0; }
            View child = shown.get(i);
            int childWidth = Math.min(child.getMeasuredWidth(), available);
            int childTop = y + (rowHeights[rows[i]] - child.getMeasuredHeight()) / 2;
            int start = rtl ? width - getPaddingRight() - x - childWidth : getPaddingLeft() + x;
            child.layout(start, childTop, start + childWidth, childTop + child.getMeasuredHeight());
            x += childWidth + gap;
        }
    }

    private List<View> shownChildren() {
        List<View> shown = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i).getVisibility() != GONE) shown.add(getChildAt(i));
        return shown;
    }
}
