package co.goob.thestalker;

// ============================================================================
// Client entrypoint — renderer + HUD registration. ADAPTER-NOTE markers below.
// ============================================================================

import co.goob.thestalker.mc.StalkerHud;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.renderer.entity.ZombieRenderer;

public class TheStalkerClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        // Scaffold pragmatism: The Stalker extends Zombie, so the vanilla zombie
        // renderer works out of the box (it reads as a dark humanoid + nameplate).
        // ADAPTER-NOTE: if ZombieRenderer's generic bound rejects the subclass in
        // 26.x, wrap it: (ctx) -> new ZombieRenderer(ctx). Custom skin is a later
        // polish task (see CLAUDE.md backlog).
        EntityRendererRegistry.register(TheStalkerMod.STALKER, ZombieRenderer::new);

        // ADAPTER-NOTE: HudRenderCallback may be replaced by HudElementRegistry in
        // current Fabric API — same swap as PaceKeeper.
        HudRenderCallback.EVENT.register((guiGraphics, tickDelta) ->
                StalkerHud.render(guiGraphics));
    }
}
