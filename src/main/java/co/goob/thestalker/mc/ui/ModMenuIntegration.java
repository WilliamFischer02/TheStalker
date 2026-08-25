package co.goob.thestalker.mc.ui;

// ============================================================================
// Mod Menu integration -- puts a working Config button on our entry in the
// Mods list, opening the same vanilla-styled screen the K key does.
//
// Mod Menu is a COMPILE-ONLY dependency and is NOT required at runtime. Fabric
// only loads an entrypoint when some mod asks for that entrypoint name, and
// only Mod Menu asks for "modmenu". With Mod Menu absent this class is never
// loaded, so there is no NoClassDefFoundError and no hard dependency.
// ============================================================================

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

public class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        // ConfigScreenFactory#create(Screen parent) lines up exactly with
        // StalkerConfigScreen(Screen lastScreen), so Done returns to the Mods
        // list rather than dumping the player back to the game.
        return StalkerConfigScreen::new;
    }
}
