package net.fabric.hex00.chatkeeper.client.chat;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

public class ChatSelectionManager {

    private static final ChatSelectionManager INSTANCE = new ChatSelectionManager();

    private boolean active;
    private boolean openedViaHotkey;
    private final Set<ChatEntry> selectedEntries = Collections.newSetFromMap(new IdentityHashMap<>());

    private ChatSelectionManager() {
    }

    public static ChatSelectionManager getInstance() {
        return INSTANCE;
    }

    public void enterSelectionMode(boolean viaHotkey) {
        this.active = true;
        this.openedViaHotkey = viaHotkey;
        this.selectedEntries.clear();
    }

    public void exitSelectionMode() {
        this.active = false;
        this.openedViaHotkey = false;
        this.selectedEntries.clear();
    }

    public void toggle(@Nullable ChatEntry entry) {
        if (entry == null) {
            return;
        }
        if (!this.selectedEntries.add(entry)) {
            this.selectedEntries.remove(entry);
        }
    }

    public void setSelected(@Nullable ChatEntry entry, boolean selected) {
        if (entry == null) {
            return;
        }
        if (selected) {
            this.selectedEntries.add(entry);
        } else {
            this.selectedEntries.remove(entry);
        }
    }

    public boolean isSelected(@Nullable ChatEntry entry) {
        return entry != null && this.selectedEntries.contains(entry);
    }

    public boolean isActive() {
        return this.active;
    }

    public boolean isOpenedViaHotkey() {
        return this.openedViaHotkey;
    }

    public List<ChatEntry> getSelectedInOrder(ChatBuffer buffer) {
        List<ChatEntry> result = new ArrayList<>();
        for (ChatEntry entry : buffer.getEntriesSnapshot()) {
            if (this.selectedEntries.contains(entry)) {
                result.add(entry);
            }
        }
        return result;
    }
}