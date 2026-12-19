package net.fabric.hex00.chatkeeper.client.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.fabric.hex00.chatkeeper.client.gui.ChatKeeperHubScreen;

public class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return ChatKeeperHubScreen::new;
    }
}