package co.goob.thestalker;

// ============================================================================
// Client entrypoint — renderer, HUD, and the settings keybind.
// ============================================================================

import co.goob.thestalker.mc.StalkerHud;
import co.goob.thestalker.mc.config.SettingsManager;
import co.goob.thestalker.mc.skin.StalkerSkins;
import co.goob.thestalker.mc.ui.StalkerConfigScreen;
import co.goob.thestalker.mc.ui.StalkerRenderer;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.resources.Identifier;

public class TheStalkerClient implements ClientModInitializer {

    /** Our HUD element's registry id (must be unique across mods). */
    private static final Identifier THREAT_HUD =
            Identifier.fromNamespaceAndPath(TheStalkerMod.MOD_ID, "threat_hud");

    /**
     * Must go through Category.register: the constructor alone does not add the
     * category to KeyMapping.Category.SORT_ORDER, so Options > Controls would
     * never list our binding. register() throws on a duplicate id, which is fine
     * because client init runs once per JVM.
     */
    private static final KeyMapping.Category STALKER_CATEGORY =
            KeyMapping.Category.register(
                    Identifier.fromNamespaceAndPath(TheStalkerMod.MOD_ID, "main"));

    private static KeyMapping openConfigKey;

    @Override
    public void onInitializeClient() {
        // Renders with the real vanilla PlayerModel, not the zombie model, so it
        // reads as a player. Fabric's EntityRendererRegistry is deprecated in
        // favour of vanilla EntityRenderers.register, which fabric-api's
        // transitive access wideners make visible to us.
        EntityRenderers.register(TheStalkerMod.STALKER, StalkerRenderer::new);

        // Skins folder + whatever skin was chosen last session.
        StalkerSkins.init(FabricLoader.getInstance().getConfigDir().resolve(TheStalkerMod.MOD_ID));
        StalkerSkins.select(SettingsManager.current().skin);

        // 26.x replaced HudRenderCallback with HudElementRegistry, and the old
        // GuiGraphics with GuiGraphicsExtractor (retained-mode GUI rendering).
        // addLast = drawn on top of the vanilla HUD.
        HudElementRegistry.addLast(THREAT_HUD,
                (extractor, deltaTracker) -> StalkerHud.render(extractor));

        // Settings screen keybind. Registered in its own category so it shows up
        // under Options > Controls like any vanilla binding, and is rebindable.
        openConfigKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.thestalker.open_config",
                InputConstants.Type.KEYSYM,
                InputConstants.KEY_K,
                STALKER_CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openConfigKey.consumeClick()) {
                if (client.screen == null) {
                    client.setScreen(new StalkerConfigScreen(null));
                }
            }
        });
    }
}
