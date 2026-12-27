package com.nstut.economybounties.board;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BoardScreenLayoutTest {
    @Test
    void playerJobsToolbarFitsAcrossGuiScales() {
        // Minecraft minimum, the wrap boundary and the 1920px screenshot at GUI scale 4.
        assertTrue(BoardBrowserLayout.wrapJobs(209));
        assertTrue(BoardBrowserLayout.wrapJobs(352));
        assertFalse(BoardBrowserLayout.wrapJobs(353));
        assertFalse(BoardBrowserLayout.wrapJobs(358));
        for (int width = 209; width <= 550; width++) {
            boolean wrap = BoardBrowserLayout.wrapJobs(width);
            int fixed = BoardBrowserLayout.VIEW_WIDTH + BoardBrowserLayout.ADD_WIDTH
                    + (wrap ? 2 * 4 : 75 + 70 + 4 * 4);
            assertTrue(width - fixed >= 88, "search clipped at " + width);
        }
    }

    @Test
    void compactEditorUsesTheWholeColumn() {
        assertEquals(205, BoardBrowserLayout.editorWidth(320 - 12 - 73 - 26 - 4));
        assertTrue(BoardBrowserLayout.editorWidth(335) >= 180);
    }

    @Test
    void compactDetailReplacesTheBrowserOnShortOrNarrowScreens() {
        assertTrue(BoardBrowserLayout.compact(209, 163));
        assertTrue(BoardBrowserLayout.compact(305, 243));
        assertTrue(BoardBrowserLayout.compact(518, 163));
        assertFalse(BoardBrowserLayout.compact(518, 283));
    }

    @Test
    void inventoryShortcutNeverClosesWhileTypingOrModalIsOpen() {
        assertFalse(BoardScreenKeyPolicy.closeOnInventoryKey(false, false, false));
        assertFalse(BoardScreenKeyPolicy.closeOnInventoryKey(true, true, false));
        assertFalse(BoardScreenKeyPolicy.closeOnInventoryKey(true, false, true));
        assertFalse(BoardScreenKeyPolicy.closeOnInventoryKey(true, true, true));
        assertTrue(BoardScreenKeyPolicy.closeOnInventoryKey(true, false, false));
    }

    @Test
    void gridHasMultipleColumnsAndMoreSpaceThanListAtUsableWidths() {
        for (int width : new int[]{410, 440, 530, 600}) {
            int gridWidth = BoardBrowserLayout.browserWidth(width, true);
            int listWidth = BoardBrowserLayout.browserWidth(width, false);
            assertTrue(gridWidth >= listWidth);
            assertTrue(width - gridWidth - 6 >= 196);
            int min = BoardBrowserLayout.gridCellMinWidth(gridWidth);
            assertTrue(BoardBrowserLayout.visibleGridColumns(gridWidth - 6, min) >= 2,
                    "grid collapsed into a list at width " + width);
        }
        assertEquals(1, BoardBrowserLayout.visibleGridColumns(90,
                BoardBrowserLayout.gridCellMinWidth(90)));
    }
}
