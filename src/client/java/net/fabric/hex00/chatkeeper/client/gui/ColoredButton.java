package net.fabric.hex00.chatkeeper.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class ColoredButton extends Button {

    public enum ColorMode {
        DEFAULT,
        GREEN,
        RED
    }

    private ColorMode colorMode = ColorMode.DEFAULT;

    public ColoredButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
    }

    public void setColorMode(ColorMode colorMode) {
        this.colorMode = colorMode != null ? colorMode : ColorMode.DEFAULT;
    }

    public ColorMode getColorMode() {
        return this.colorMode;
    }

    @Override
    protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (this.colorMode == ColorMode.DEFAULT) {
            super.renderWidget(guiGraphics, mouseX, mouseY, partialTick);
            return;
        }

        boolean hovered = this.isHoveredOrFocused();
        int fillColor;
        int borderColor;

        if (this.colorMode == ColorMode.GREEN) {
            fillColor = hovered ? 0xE0388E3C : 0xE02E7D32;
            borderColor = hovered ? 0xFFFFFFFF : 0xFF66BB6A;
        } else {
            fillColor = hovered ? 0xE0D32F2F : 0xE0B71C1C;
            borderColor = hovered ? 0xFFFFFFFF : 0xFFEF5350;
        }

        guiGraphics.fill(this.getX(), this.getY(), this.getRight(), this.getBottom(), fillColor);
        guiGraphics.renderOutline(this.getX(), this.getY(), this.getWidth(), this.getHeight(), borderColor);

        int textColor = this.active ? 0xFFFFFF : 0xA0A0A0;
        this.renderString(
                guiGraphics,
                Minecraft.getInstance().font,
                textColor | (Mth.ceil(this.alpha * 255.0F) << 24)
        );
    }
}