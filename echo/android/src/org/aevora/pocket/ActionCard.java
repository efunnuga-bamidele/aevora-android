package org.aevora.pocket;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Inline review card for an Android handoff: a title, detail lines, one primary verb and Cancel. */
final class ActionCard extends LinearLayout {
    static final String TAG = "actionCard";

    private final ActionCardText.Summary summary;
    private final Button primary, cancel;
    private final TextView outcome;
    private boolean finished;

    ActionCard(Context context, EchoTheme theme, ActionCardText.Summary summary, Runnable onPrimary, Runnable onCancel) {
        super(context);
        this.summary = summary;
        setOrientation(VERTICAL);
        setTag(TAG);
        int pad = dp(14);
        setPadding(pad, dp(12), pad, dp(12));
        setBackground(rounded(theme.surface, theme.outline, dp(16)));
        LayoutParams spacing = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        spacing.topMargin = dp(8);
        spacing.bottomMargin = dp(8);
        setLayoutParams(spacing);

        TextView title = text(summary.title, 16, theme.text);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        addView(title);
        for (String line : summary.lines) {
            TextView detail = text(line, 14, theme.muted);
            detail.setPadding(0, dp(4), 0, 0);
            addView(detail);
        }

        LinearLayout buttons = new LinearLayout(context);
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, dp(10), 0, 0);
        cancel = button(new Button(context), "Cancel", theme.text, rounded(0, theme.outline, dp(24)));
        cancel.setContentDescription("Cancel " + summary.verb().toLowerCase(java.util.Locale.UK));
        primary = button(new ApprovalButton(context), summary.verb(), theme.accentInk, rounded(theme.accent, 0, dp(24)));
        primary.setContentDescription(summary.spoken());
        primary.setFilterTouchesWhenObscured(true);
        cancel.setOnClickListener(view -> { if (!finished) onCancel.run(); });
        primary.setOnClickListener(view -> { if (!finished) onPrimary.run(); });
        buttons.addView(cancel);
        LayoutParams gap = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        gap.setMarginStart(dp(10));
        buttons.addView(primary, gap);
        addView(buttons, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        outcome = text("", 14, theme.muted);
        outcome.setPadding(0, dp(8), 0, 0);
        outcome.setVisibility(GONE);
        outcome.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(outcome);
    }

    ActionCardText.Summary summary() { return summary; }

    boolean isFinished() { return finished; }

    /** Disables both buttons and shows a short outcome such as "Opened Maps", "Cancelled" or a next step. */
    void finish(String result) {
        finished = true;
        primary.setEnabled(false);
        cancel.setEnabled(false);
        primary.setAlpha(0.5f);
        cancel.setAlpha(0.5f);
        outcome.setText(result);
        outcome.setVisibility(VISIBLE);
    }

    private TextView text(String value, int size, int colour) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(colour);
        view.setTextIsSelectable(false);
        return view;
    }

    private Button button(Button button, String label, int colour, GradientDrawable background) {
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTextColor(colour);
        button.setBackground(background);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinWidth(dp(88));
        button.setMinimumWidth(dp(88));
        button.setPadding(dp(18), 0, dp(18), 0);
        return button;
    }

    private static final class ApprovalButton extends Button {
        ApprovalButton(Context context) { super(context); }

        @Override public boolean onFilterTouchEventForSecurity(MotionEvent event) {
            boolean partiallyObscured = (event.getFlags() & MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED) != 0;
            if (!partiallyObscured && super.onFilterTouchEventForSecurity(event)) return true;

            MotionEvent cancel = MotionEvent.obtain(event);
            try {
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.onTouchEvent(cancel);
            } finally {
                cancel.recycle();
            }
            return false;
        }
    }

    private GradientDrawable rounded(int fill, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        shape.setCornerRadius(radius);
        return shape;
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
