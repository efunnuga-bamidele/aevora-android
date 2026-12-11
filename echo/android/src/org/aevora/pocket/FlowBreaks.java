package org.aevora.pocket;

/** Android-free row breaking for {@link FlowRow}: items keep their order and wrap when the next one will not fit. */
final class FlowBreaks {
    private FlowBreaks() {}

    /**
     * Returns the row index of each item. An item wider than the row starts its own row and is clamped
     * to the row width by the caller, so nothing is pushed off screen.
     */
    static int[] rows(int[] widths, int available, int gap) {
        int[] rows = new int[widths.length];
        int row = 0, used = 0;
        for (int i = 0; i < widths.length; i++) {
            int width = Math.min(Math.max(widths[i], 0), Math.max(available, 0));
            if (i > 0 && used + gap + width > available) { row++; used = 0; }
            else if (i > 0) used += gap;
            rows[i] = row;
            used += width;
        }
        return rows;
    }

    static int rowCount(int[] rows) {
        return rows.length == 0 ? 0 : rows[rows.length - 1] + 1;
    }
}
