package org.aevora.pocket;

import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.LineBackgroundSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.widget.TextView;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Styles supported reply syntax without altering the selectable source text. */
final class ReplyTypography {
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})([^\\r\\n]*)\\r?$");
    private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})[ \\t]+(?=\\S)");
    private static final Pattern LIST = Pattern.compile("^[ \\t]*(?:[-+*•]|[0-9]{1,9}[.)])[ \\t]+(?=\\S)");
    private static final Pattern INLINE_CODE = Pattern.compile("(?<!`)`([^`]+)`(?!`)");

    private ReplyTypography() {}

    static CharSequence style(String source, TextView view, EchoTheme theme) {
        if (source.isEmpty()) return source;
        SpannableString result = new SpannableString(source);
        String fence = null;
        for (int start = 0; start < source.length();) {
            int newline = source.indexOf('\n', start);
            int end = newline < 0 ? source.length() : newline;
            String line = source.substring(start, end);
            Matcher delimiter = FENCE.matcher(line);
            if (delimiter.matches() && (fence == null || closesFence(fence, delimiter))) {
                fence = fence == null ? delimiter.group(1) : null;
                span(result, new ForegroundColorSpan(theme.muted), start, end);
                span(result, new TypefaceSpan("monospace"), start, end);
            } else if (fence != null) {
                span(result, new TypefaceSpan("monospace"), start, end);
                span(result, new LineBackgroundSpan.Standard(theme.surface), start, newline < 0 ? end : end + 1);
            } else {
                styleProse(result, view, theme, line, start, end);
            }
            start = end + 1;
        }
        return result;
    }

    private static boolean closesFence(String opening, Matcher delimiter) {
        String closing = delimiter.group(1);
        return closing.charAt(0) == opening.charAt(0) && closing.length() >= opening.length()
            && delimiter.group(2).trim().isEmpty();
    }

    private static void styleProse(SpannableString result, TextView view, EchoTheme theme,
                                   String line, int start, int end) {
        Matcher heading = HEADING.matcher(line);
        if (heading.find()) {
            int title = start + heading.end();
            span(result, new ForegroundColorSpan(theme.muted), start, title);
            span(result, new RelativeSizeSpan(0.82f), start, title);
            span(result, new StyleSpan(Typeface.BOLD), title, end);
            span(result, new RelativeSizeSpan(heading.group(1).length() < 3 ? 1.24f : 1.10f), title, end);
        }
        Matcher list = LIST.matcher(line);
        if (list.find()) {
            int markerEnd = start + list.end();
            int indent = Math.round(view.getPaint().measureText(line, 0, list.end()));
            span(result, new LeadingMarginSpan.Standard(0, indent), start, end);
            span(result, new ForegroundColorSpan(theme.accent), start, markerEnd);
        }
        Matcher inline = INLINE_CODE.matcher(line);
        while (inline.find()) {
            int codeStart = start + inline.start(1), codeEnd = start + inline.end(1);
            span(result, new TypefaceSpan("monospace"), codeStart, codeEnd);
            span(result, new BackgroundColorSpan(theme.surface), codeStart, codeEnd);
        }
    }

    private static void span(SpannableString text, Object style, int start, int end) {
        if (end > start) text.setSpan(style, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
