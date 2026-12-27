package com.nstut.economybounties.client;

import com.nstut.openui.api.ButtonWidget;
import com.nstut.openui.api.UIComponent;
import com.nstut.openui.api.Ui;
import com.nstut.openui.api.UiRender;
import com.nstut.openui.controls.IconWidget;
import com.nstut.openui.layout.Alignment;
import com.nstut.openui.theme.ButtonAppearance;

/** Board controls retain OpenUI's input, keyboard navigation and semantic fills. */
final class BoardUi {
    private BoardUi() { }

    static BoardButton button(String label, Runnable action) {
        return new BoardButton(label).onClick(action);
    }

    static final class BoardButton extends ButtonWidget {
        private BoardButton(String label) {
            super(label);
            height(16);
        }

        BoardButton onClick(Runnable action) {
            onPress(action);
            return this;
        }

        @Override
        public ButtonAppearance.Paint appearance(float eased, boolean enabled, boolean focused) {
            var paint = super.appearance(eased, enabled, focused);
            var colors = theme().colors();
            // The fill can ease out after pointer exit. The bright edge must disappear immediately.
            int edge = UiRender.mix(colors.surfaceRaised(), colors.onSurface(), enabled ? 0.24F : 0.10F);
            if (enabled && isHovered()) edge = colors.onSurface();
            else if (enabled && focused) edge = colors.primary();
            return new ButtonAppearance.Paint(paint.fill(), edge, paint.text(), paint.secondaryText());
        }
    }

    // Eight-pixel marks keep controls readable without relying on font glyph coverage.
    enum Mark {
        SEARCH(60,66,66,66,60,6,3,1), GRID(119,119,119,0,119,119,119,0),
        LIST(0,191,0,191,0,191,0,0), ARROW(0,8,4,254,254,4,8,0),
        CHECK(0,1,3,6,140,216,112,32), LOCK(60,66,66,255,231,231,255,0),
        PERSON(24,60,60,24,0,126,255,255), TEAM(102,102,0,102,255,255,0,0),
        CLOCK(60,66,145,145,141,129,66,60), PIN(62,28,28,62,8,8,8,0),
        STAR(0b00000100000,
             0b00000100000,
             0b00001110000,
             0b00001110000,
             0b11111111111,
             0b01111111110,
             0b00111111100,
             0b00111111100,
             0b00111011100,
             0b00110001100,
             0b00100000100),
        GLOBE(0b00011111000,
              0b00100100100,
              0b01001010010,
              0b10010001001,
              0b10010001001,
              0b11111111111,
              0b10010001001,
              0b10010001001,
              0b01001010010,
              0b00100100100,
              0b00011111000),
        PLUS(0,24,24,126,126,24,24,0),
        CLOSE(0,66,36,24,24,36,66,0), BACK(0,16,32,127,127,32,16,0),
        REFRESH(60,66,129,128,135,67,61,1), ALERT(24,24,24,24,24,0,24,0);
        final int[] rows;
        Mark(int... rows) { this.rows = rows; }
    }

    static UIComponent mark(Mark shape) {
        int size = shape.rows.length;
        class PixelIcon {
            final IconWidget icon = IconWidget.custom(size, g -> {
                int ink = color();
                for (int y = 0; y < size; y++)
                    for (int x = 0; x < size; x++)
                        if ((shape.rows[y] & (1 << (size - 1 - x))) != 0) g.fill(x, y, x + 1, y + 1, ink);
            });
            int color() {
                int ink = icon.theme().colors().onSurface();
                // Follow the theme's foreground brightness, including live theme changes.
                boolean brightInk = ((ink >>> 8) & 255) >= 128;
                return switch (shape) {
                    case STAR -> brightInk ? 0xFFFFCE48 : 0xFF935800;
                    case GLOBE -> brightInk ? 0xFF81CEFF : 0xFF145DA0;
                    default -> ink;
                };
            }
        }
        return new PixelIcon().icon;
    }

    static ButtonWidget tool(String caption, Mark shape, Runnable action, boolean selected) {
        var b = button(caption, action).content(mark(shape)).activeIndicator().height(18);
        b.setActive(selected);
        b.tooltip(caption);
        return b;
    }

    static UIComponent meter(long value, long total) {
        var row = Ui.row().gap(1);
        int cells = total > 1 && total <= 12 ? (int) total : 1;
        for (int i = 0; i < cells; i++) {
            double ratio = cells > 1 ? (i < value ? 1 : 0)
                    : total > 0 ? Math.min(1, Math.max(0, (double) value / total)) : 0;
            row.child(Ui.progress(com.nstut.openui.state.Signals.of(ratio)).height(5).flex());
        }
        return row.height(5).tooltip(value + " / " + total);
    }

    static UIComponent coin(int size) {
        return IconWidget.texture("economy", "textures/item/coin.png", 16, 16).size(size);
    }

    static UIComponent money(String amount) {
        // Preserve fractional rewards and unfinished edits verbatim across Economy versions.
        String value = amount == null || amount.isBlank() ? "0" : amount;
        return Ui.row(coin(8), Ui.text(value).nowrap().ellipsis(true).flex())
                .align(Alignment.CENTER).gap(3).tooltip(value);
    }
}
