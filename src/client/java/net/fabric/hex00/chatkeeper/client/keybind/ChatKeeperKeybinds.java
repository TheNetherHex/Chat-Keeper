package net.fabric.hex00.chatkeeper.client.keybind;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabric.hex00.chatkeeper.client.chat.ChatBuffer;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogSaver;
import net.fabric.hex00.chatkeeper.client.chat.ChatSelectionManager;
import net.fabric.hex00.chatkeeper.client.gui.LogsScreen;
import net.fabric.hex00.chatkeeper.client.util.ToastHelper;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

import java.nio.file.Path;

public final class ChatKeeperKeybinds {

    private static final String CATEGORY = "key.categories.chatkeeper";

    private static KeyMapping saveAllKey;
    private static KeyMapping saveSelectedKey;
    private static KeyMapping openLogsKey;

    private ChatKeeperKeybinds() {
    }

    public static void register() {
        saveAllKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.chatkeeper.save_all",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        saveSelectedKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.chatkeeper.save_selected",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        openLogsKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.chatkeeper.open_logs",
                InputConstants.Type.KEYSYM,
                InputConstants.UNKNOWN.getValue(),
                CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (saveAllKey.consumeClick()) {
                if (client.player == null) {
                    continue;
                }
                ChatBuffer buffer = ChatBuffer.getInstance();
                if (buffer.isEmpty()) {
                    ToastHelper.showEmptyToast();
                } else {
                    Path savedPath = ChatLogSaver.save(
                            buffer.getEntriesSnapshot(),
                            buffer.getConnectionType(),
                            buffer.getTargetName()
                    );
                    if (savedPath != null) {
                        ToastHelper.showSavedToast(savedPath.toString());
                    }
                }
            }

            while (saveSelectedKey.consumeClick()) {
                if (client.player == null) {
                    continue;
                }
                ChatSelectionManager.getInstance().enterSelectionMode(true);
                client.setScreen(new ChatScreen(""));
            }

            while (openLogsKey.consumeClick()) {
                if (client.player == null) {
                    continue;
                }
                onOpenLogsPressed();
            }
        });
    }

    private static void onOpenLogsPressed() {
        Minecraft.getInstance().setScreen(new LogsScreen(null));
    }
}