package net.fabric.hex00.chatkeeper.client.util;

import net.fabric.hex00.chatkeeper.client.config.ChatKeeperConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

public final class ToastHelper {

    private ToastHelper() {
    }

    public static void showSavedToast(String savedPath) {
        showSavedToast("toast.chatkeeper.saved.title", savedPath);
    }

    public static void showSavedToast(String titleTranslationKey, String savedPath) {
        showMultilineToast(
                Component.translatable(titleTranslationKey),
                Component.literal(savedPath)
        );
    }

    public static void showEmptyToast() {
        showMultilineToast(
                Component.translatable("toast.chatkeeper.empty.title"),
                Component.translatable("toast.chatkeeper.empty.desc")
        );
    }

    public static void showNothingSelectedToast() {
        showMultilineToast(
                Component.translatable("toast.chatkeeper.nothing_selected.title"),
                Component.translatable("toast.chatkeeper.nothing_selected.desc")
        );
    }

    private static void showMultilineToast(Component title, Component description) {
        if (!ChatKeeperConfig.getInstance().showToastNotifications) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        SystemToast toast = SystemToast.multiline(
                client,
                new SystemToast.SystemToastId(),
                title,
                description
        );
        client.getToasts().addToast(toast);
    }
}