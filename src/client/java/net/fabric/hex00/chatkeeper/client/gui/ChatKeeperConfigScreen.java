package net.fabric.hex00.chatkeeper.client.gui;

import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.fabric.hex00.chatkeeper.client.config.ChatKeeperConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public final class ChatKeeperConfigScreen {

    private ChatKeeperConfigScreen() {
    }

    public static Screen create(@Nullable Screen parent) {
        ChatKeeperConfig config = ChatKeeperConfig.getInstance();

        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable("config.chatkeeper.title"));

        builder.setSavingRunnable(ChatKeeperConfig::save);

        ConfigCategory general = builder.getOrCreateCategory(
                Component.translatable("config.chatkeeper.category.general")
        );
        ConfigEntryBuilder entryBuilder = builder.entryBuilder();

        general.addEntry(entryBuilder
                .startBooleanToggle(
                        Component.translatable("config.chatkeeper.auto_save"),
                        config.autoSaveOnDisconnect
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.chatkeeper.auto_save.tooltip"))
                .setSaveConsumer(val -> config.autoSaveOnDisconnect = val)
                .build()
        );

        general.addEntry(entryBuilder
                .startBooleanToggle(
                        Component.translatable("config.chatkeeper.show_toasts"),
                        config.showToastNotifications
                )
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.chatkeeper.show_toasts.tooltip"))
                .setSaveConsumer(val -> config.showToastNotifications = val)
                .build()
        );

        general.addEntry(entryBuilder
                .startBooleanToggle(
                        Component.translatable("config.chatkeeper.include_timestamps"),
                        config.includeTimestamps
                )
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.chatkeeper.include_timestamps.tooltip"))
                .setSaveConsumer(val -> config.includeTimestamps = val)
                .build()
        );

        general.addEntry(entryBuilder
                .startIntField(
                        Component.translatable("config.chatkeeper.max_buffer"),
                        config.maxBufferMessages
                )
                .setDefaultValue(5000)
                .setMin(100)
                .setMax(100000)
                .setTooltip(Component.translatable("config.chatkeeper.max_buffer.tooltip"))
                .setSaveConsumer(val -> config.maxBufferMessages = val)
                .build()
        );

        return builder.build();
    }
}