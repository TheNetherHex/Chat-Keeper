package net.fabric.hex00.chatkeeper.client;

import net.fabric.hex00.chatkeeper.client.chat.ChatBuffer;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogSaver;
import net.fabric.hex00.chatkeeper.client.chat.ChatSelectionManager;
import net.fabric.hex00.chatkeeper.client.chat.FavoritesManager;
import net.fabric.hex00.chatkeeper.client.config.ChatKeeperConfig;
import net.fabric.hex00.chatkeeper.client.gui.LogsScreen;
import net.fabric.hex00.chatkeeper.client.keybind.ChatKeeperKeybinds;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public class ChatKeeperClient implements ClientModInitializer {

	public static final String MOD_ID = "chatkeeper";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitializeClient() {
		ChatKeeperConfig.load();
		FavoritesManager.getInstance().load();
		ChatKeeperKeybinds.register();
		registerConnectionEvents();
		registerPauseScreenButton();
		LOGGER.info("Chat Keeper initialized.");
	}

	private void registerPauseScreenButton() {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (screen instanceof PauseScreen) {
				Component label = Component.translatable("gui.chatkeeper.logs_menu");
				int btnW = client.font.width(label) + 14;
				int x = scaledWidth - btnW - 8;
				int y = 8;

				Screens.getButtons(screen).add(
						Button.builder(label, button -> client.setScreen(new LogsScreen(screen)))
								.bounds(x, y, btnW, 20)
								.build()
				);
			}
		});
	}

	private void registerConnectionEvents() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
				saveConnectionContext(client)
		);

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ChatSelectionManager.getInstance().exitSelectionMode();
			ChatBuffer buffer = ChatBuffer.getInstance();
			if (ChatKeeperConfig.getInstance().autoSaveOnDisconnect && !buffer.isEmpty()) {
				Path savedPath = ChatLogSaver.save(
						buffer.getEntriesSnapshot(),
						buffer.getConnectionType(),
						buffer.getTargetName()
				);
				if (savedPath != null) {
					LOGGER.info("Auto-saved chat log to {}", savedPath);
				}
			}
			buffer.clear();
		});
	}

	private static void saveConnectionContext(Minecraft client) {
		IntegratedServer singleplayerServer = client.getSingleplayerServer();
		if (singleplayerServer != null) {
			String worldName = singleplayerServer.getWorldData().getLevelName();
			ChatBuffer.getInstance().setConnectionContext(
					ChatBuffer.ConnectionType.SINGLEPLAYER,
					worldName
			);
			return;
		}

		ServerData serverData = client.getCurrentServer();
		String serverIp = serverData != null ? serverData.ip : "unknown_server";
		ChatBuffer.getInstance().setConnectionContext(
				ChatBuffer.ConnectionType.MULTIPLAYER,
				serverIp
		);
	}
}