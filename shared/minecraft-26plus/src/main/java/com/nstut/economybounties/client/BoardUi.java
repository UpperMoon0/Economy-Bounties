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
