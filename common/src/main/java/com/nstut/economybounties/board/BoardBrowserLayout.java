package com.nstut.economybounties.board;

/**
 * Screen-scale-independent order browser geometry. Grid must retain at least
 * two actual columns at reasonable GUI widths instead of being a wide list.
 */
public final class BoardBrowserLayout {
    private BoardBrowserLayout() { }

    public static final int ADD_WIDTH = 22;
    public static final int VIEW_WIDTH = 22 + 2 + 22;

    /** Budget for the longer Player Jobs row, including all four gaps. */
    public static boolean wrapJobs(int width) {
        return width < 110 + 75 + 70 + VIEW_WIDTH + ADD_WIDTH + 4 * 4;
    }

    public static boolean compact(int mainWidth, int contentHeight) {
        return mainWidth < 420 || contentHeight < 200;
    }

    public static int editorWidth(int availableWidth) {
        return availableWidth < 335 ? availableWidth : availableWidth * 55 / 100;
    }

    public static int browserWidth(int availableWidth, boolean grid) {
        // Reserve the detail footer, including all three actions for a ready personal order.
        return Math.max(80, Math.min(availableWidth - 202, availableWidth * (grid ? 67 : 55) / 100));
    }

    public static int gridCellMinWidth(int browserWidth) {
        // Allow card inset and grid gap without sacrificing the last column.
        int usable = Math.max(1, browserWidth - 10);
        int columns = usable >= 355 ? 3 : usable >= 155 ? 2 : 1;
        return Math.max(1, (usable - 4 * (columns - 1)) / columns);
    }

    /** Same integer column calculation as OpenUI VirtualGrid. */
    public static int visibleGridColumns(int actualViewportWidth, int minCellWidth) {
        return Math.max(1, (Math.max(1, actualViewportWidth) + 4) / (minCellWidth + 4));
    }
}
