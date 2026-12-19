package net.fabric.hex00.chatkeeper.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public class ChatKeeperHubScreen extends Screen {

    @Nullable
    private final Screen parent;

    public ChatKeeperHubScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.chatkeeper.hub.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int btnWidth = 200;
        int btnHeight = 20;
        int gap = 6;
        int centerX = (this.width - btnWidth) / 2;
        int startY = this.height / 2 - 30;

        this.addRenderableWidget(
                Button.builder(
                                Component.translatable("gui.chatkeeper.hub.open_logs"),
                                btn -> {
                                    if (this.minecraft != null) {
                                        this.minecraft.setScreen(new LogsScreen(this));
                                    }
                                }
                        )
                        .bounds(centerX, startY, btnWidth, btnHeight)
                        .build()
        );

        this.addRenderableWidget(
                Button.builder(
                                Component.translatable("gui.chatkeeper.hub.settings"),
                                btn -> {
                                    if (this.minecraft != null) {
                                        this.minecraft.setScreen(ChatKeeperConfigScreen.create(this));
                                    }
                                }
                        )
                        .bounds(centerX, startY + btnHeight + gap, btnWidth, btnHeight)
                        .build()
        );

        this.addRenderableWidget(
                Button.builder(
                                Component.translatable("gui.chatkeeper.logs.back"),
                                btn -> this.onClose()
                        )
                        .bounds(centerX, startY + (btnHeight + gap) * 2 + 6, btnWidth, btnHeight)
                        .build()
        );
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 54, 0xFFFFFF);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}