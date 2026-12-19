package net.fabric.hex00.chatkeeper.client.chat;

import org.jetbrains.annotations.Nullable;

public interface ChatComponentSelectionAccess {

    int chatkeeper$getLineIndexAt(double mouseX, double mouseY, boolean ignoreHorizontalBounds);

    @Nullable
    ChatEntry chatkeeper$getEntryAtLineIndex(int lineIndex);

    @Nullable
    ChatEntry chatkeeper$getEntryAt(double mouseX, double mouseY);
}