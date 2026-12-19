package net.fabric.hex00.chatkeeper.client.mixin;

import net.fabric.hex00.chatkeeper.client.chat.ChatBuffer;
import net.fabric.hex00.chatkeeper.client.chat.ChatComponentSelectionAccess;
import net.fabric.hex00.chatkeeper.client.chat.ChatEntry;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogSaver;
import net.fabric.hex00.chatkeeper.client.chat.ChatSelectionManager;
import net.fabric.hex00.chatkeeper.client.gui.ColoredButton;
import net.fabric.hex00.chatkeeper.client.gui.LogsScreen;
import net.fabric.hex00.chatkeeper.client.util.ToastHelper;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;
import java.util.List;

@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin extends Screen {

    @Shadow
    protected EditBox input;

    @Unique
    private Button chatkeeper$saveAllButton;

    @Unique
    private ColoredButton chatkeeper$saveSelectedButton;

    @Unique
    private Button chatkeeper$logsMenuButton;

    @Unique
    private ColoredButton chatkeeper$cancelSelectionButton;

    @Unique
    private boolean chatkeeper$isDraggingSelection;

    @Unique
    private boolean chatkeeper$dragTargetState;

    @Unique
    private int chatkeeper$lastDraggedLineIndex = -1;

    protected ChatScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void chatkeeper$onInit(CallbackInfo ci) {
        Component saveAllLabel = Component.translatable("gui.chatkeeper.save_all");
        Component saveSelectedLabel = Component.translatable("gui.chatkeeper.save_selected");
        Component logsMenuLabel = Component.translatable("gui.chatkeeper.logs_menu");

        int saveAllWidth = this.font.width(saveAllLabel) + 14;
        int saveSelectedWidth = this.font.width(saveSelectedLabel) + 14;
        int logsMenuWidth = this.font.width(logsMenuLabel) + 14;

        int y = 8;
        int height = 20;
        int rightMargin = 8;
        int gap = 4;

        int logsMenuX = this.width - rightMargin - logsMenuWidth;
        int saveSelectedX = logsMenuX - gap - saveSelectedWidth;
        int saveAllX = saveSelectedX - gap - saveAllWidth;

        this.chatkeeper$saveAllButton = this.addRenderableWidget(
                Button.builder(saveAllLabel, button -> this.chatkeeper$onSaveAllPressed())
                        .bounds(saveAllX, y, saveAllWidth, height)
                        .build()
        );

        this.chatkeeper$saveSelectedButton = this.addRenderableWidget(
                new ColoredButton(
                        saveSelectedX,
                        y,
                        saveSelectedWidth,
                        height,
                        saveSelectedLabel,
                        button -> this.chatkeeper$onSaveSelectedPressed()
                )
        );

        this.chatkeeper$logsMenuButton = this.addRenderableWidget(
                Button.builder(logsMenuLabel, button -> this.chatkeeper$onLogsMenuPressed())
                        .bounds(logsMenuX, y, logsMenuWidth, height)
                        .build()
        );

        int cancelSize = 20;
        int cancelX = saveSelectedX + (saveSelectedWidth - cancelSize) / 2;
        int cancelY = 8 + 20 + 4;

        this.chatkeeper$cancelSelectionButton = this.addRenderableWidget(
                new ColoredButton(
                        cancelX,
                        cancelY,
                        cancelSize,
                        cancelSize,
                        Component.literal("✕"),
                        button -> this.chatkeeper$onCancelSelectionPressed()
                )
        );
        this.chatkeeper$cancelSelectionButton.setColorMode(ColoredButton.ColorMode.RED);

        this.chatkeeper$isDraggingSelection = false;
        this.chatkeeper$lastDraggedLineIndex = -1;
        this.chatkeeper$updateButtonStates();
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void chatkeeper$onRemoved(CallbackInfo ci) {
        this.chatkeeper$isDraggingSelection = false;
        this.chatkeeper$lastDraggedLineIndex = -1;
        if (ChatSelectionManager.getInstance().isActive()) {
            ChatSelectionManager.getInstance().exitSelectionMode();
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void chatkeeper$onKeyPressed(
            int keyCode,
            int scanCode,
            int modifiers,
            CallbackInfoReturnable<Boolean> cir
    ) {
        this.chatkeeper$restoreInputFocusIfButtonFocused();

        ChatSelectionManager selection = ChatSelectionManager.getInstance();
        if (!selection.isActive()) {
            return;
        }

        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && Screen.hasControlDown()) {
            this.chatkeeper$saveSelectedAndExit();
            cir.setReturnValue(true);
            return;
        }

        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            boolean viaHotkey = selection.isOpenedViaHotkey();
            selection.exitSelectionMode();
            this.chatkeeper$isDraggingSelection = false;
            this.chatkeeper$lastDraggedLineIndex = -1;

            if (viaHotkey) {
                if (this.minecraft != null) {
                    this.minecraft.setScreen(null);
                }
            } else {
                this.chatkeeper$updateButtonStates();
            }
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void chatkeeper$onMouseClicked(
            double mouseX,
            double mouseY,
            int button,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT
                || !ChatSelectionManager.getInstance().isActive()
                || mouseY >= this.height - 16) {
            return;
        }

        for (GuiEventListener child : this.children()) {
            if (child instanceof AbstractWidget widget && widget.visible && this.chatkeeper$isMouseInsideWidget(widget, mouseX, mouseY)) {
                if (!widget.active) {
                    cir.setReturnValue(true);
                }
                return;
            }
        }

        if (this.minecraft != null) {
            ChatComponentSelectionAccess access = (ChatComponentSelectionAccess) this.minecraft.gui.getChat();
            int lineIndex = access.chatkeeper$getLineIndexAt(mouseX, mouseY, false);
            if (lineIndex >= 0) {
                ChatEntry entry = access.chatkeeper$getEntryAtLineIndex(lineIndex);
                if (entry != null) {
                    ChatSelectionManager selection = ChatSelectionManager.getInstance();
                    boolean newState = !selection.isSelected(entry);
                    selection.setSelected(entry, newState);
                    this.chatkeeper$isDraggingSelection = true;
                    this.chatkeeper$dragTargetState = newState;
                    this.chatkeeper$lastDraggedLineIndex = lineIndex;
                }
            }
        }

        cir.setReturnValue(true);
    }

    @Inject(method = "mouseClicked", at = @At("RETURN"))
    private void chatkeeper$onMouseClickedReturn(
            double mouseX,
            double mouseY,
            int button,
            CallbackInfoReturnable<Boolean> cir
    ) {
        this.chatkeeper$restoreInputFocusIfButtonFocused();
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && ChatSelectionManager.getInstance().isActive()
                && this.chatkeeper$isDraggingSelection
                && mouseY < this.height - 16
                && this.minecraft != null) {
            ChatComponentSelectionAccess access = (ChatComponentSelectionAccess) this.minecraft.gui.getChat();
            int currentLineIndex = access.chatkeeper$getLineIndexAt(mouseX, mouseY, true);
            if (currentLineIndex >= 0) {
                int from = Math.min(this.chatkeeper$lastDraggedLineIndex, currentLineIndex);
                int to = Math.max(this.chatkeeper$lastDraggedLineIndex, currentLineIndex);
                ChatSelectionManager selection = ChatSelectionManager.getInstance();
                for (int idx = from; idx <= to; idx++) {
                    ChatEntry entry = access.chatkeeper$getEntryAtLineIndex(idx);
                    if (entry != null) {
                        selection.setSelected(entry, this.chatkeeper$dragTargetState);
                    }
                }
                this.chatkeeper$lastDraggedLineIndex = currentLineIndex;
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && this.chatkeeper$isDraggingSelection) {
            this.chatkeeper$isDraggingSelection = false;
            this.chatkeeper$lastDraggedLineIndex = -1;
            if (ChatSelectionManager.getInstance().isActive()) {
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Unique
    private void chatkeeper$restoreInputFocusIfButtonFocused() {
        GuiEventListener focused = this.getFocused();
        if (this.input != null && (focused == this.chatkeeper$saveAllButton
                || focused == this.chatkeeper$saveSelectedButton
                || focused == this.chatkeeper$logsMenuButton
                || focused == this.chatkeeper$cancelSelectionButton)) {
            this.setFocused(this.input);
        }
    }

    @Unique
    private boolean chatkeeper$isMouseInsideWidget(AbstractWidget widget, double mouseX, double mouseY) {
        return mouseX >= widget.getX()
                && mouseX < widget.getRight()
                && mouseY >= widget.getY()
                && mouseY < widget.getBottom();
    }

    @Unique
    private void chatkeeper$updateButtonStates() {
        boolean selectionActive = ChatSelectionManager.getInstance().isActive();

        this.chatkeeper$saveAllButton.active = !selectionActive;
        this.chatkeeper$logsMenuButton.active = !selectionActive;

        this.chatkeeper$saveSelectedButton.setColorMode(
                selectionActive ? ColoredButton.ColorMode.GREEN : ColoredButton.ColorMode.DEFAULT
        );

        this.chatkeeper$cancelSelectionButton.visible = selectionActive;
        this.chatkeeper$cancelSelectionButton.active = selectionActive;
    }

    @Unique
    private void chatkeeper$onSaveAllPressed() {
        ChatBuffer buffer = ChatBuffer.getInstance();
        if (buffer.isEmpty()) {
            ToastHelper.showEmptyToast();
            return;
        }

        Path savedPath = ChatLogSaver.save(
                buffer.getEntriesSnapshot(),
                buffer.getConnectionType(),
                buffer.getTargetName()
        );
        if (savedPath != null) {
            ToastHelper.showSavedToast(savedPath.toString());
        }
    }

    @Unique
    private void chatkeeper$onSaveSelectedPressed() {
        ChatSelectionManager selection = ChatSelectionManager.getInstance();
        if (!selection.isActive()) {
            selection.enterSelectionMode(false);
            this.chatkeeper$updateButtonStates();
            return;
        }

        this.chatkeeper$saveSelectedAndExit();
    }

    @Unique
    private void chatkeeper$saveSelectedAndExit() {
        ChatSelectionManager selection = ChatSelectionManager.getInstance();
        ChatBuffer buffer = ChatBuffer.getInstance();
        List<ChatEntry> selected = selection.getSelectedInOrder(buffer);
        if (selected.isEmpty()) {
            ToastHelper.showNothingSelectedToast();
            return;
        }

        Path savedPath = ChatLogSaver.save(
                selected,
                buffer.getConnectionType(),
                buffer.getTargetName()
        );
        if (savedPath != null) {
            ToastHelper.showSavedToast("toast.chatkeeper.selected_saved.title", savedPath.toString());
        }

        boolean viaHotkey = selection.isOpenedViaHotkey();
        selection.exitSelectionMode();
        this.chatkeeper$isDraggingSelection = false;
        this.chatkeeper$lastDraggedLineIndex = -1;

        if (viaHotkey) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(null);
            }
        } else {
            this.chatkeeper$updateButtonStates();
        }
    }

    @Unique
    private void chatkeeper$onCancelSelectionPressed() {
        ChatSelectionManager selection = ChatSelectionManager.getInstance();
        boolean viaHotkey = selection.isOpenedViaHotkey();
        selection.exitSelectionMode();
        this.chatkeeper$isDraggingSelection = false;
        this.chatkeeper$lastDraggedLineIndex = -1;

        if (viaHotkey) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(null);
            }
        } else {
            this.chatkeeper$updateButtonStates();
        }
    }

    @Unique
    private void chatkeeper$onLogsMenuPressed() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(new LogsScreen((ChatScreen) (Object) this));
        }
    }
}