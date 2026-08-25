package co.goob.thestalker.mc.ui;

// ============================================================================
// CLIENT-ONLY. Renders The Stalker with the real vanilla PlayerModel rather
// than the zombie model, so it reads as a player: 3D swinging arms, correct
// proportions, and the outer hat/jacket overlay layer.
//
// No third-party mod is involved -- PlayerModel is vanilla, and reusing it is
// more faithful than any kitbash would be.
// ============================================================================

import co.goob.thestalker.mc.StalkerEntity;
import co.goob.thestalker.mc.config.SettingsManager;
import co.goob.thestalker.mc.skin.StalkerSkins;

import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;

public class StalkerRenderer
        extends HumanoidMobRenderer<StalkerEntity, AvatarRenderState, PlayerModel> {

    private final PlayerModel classicModel;
    private final PlayerModel slimModel;

    public StalkerRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        this.classicModel = super.getModel();
        this.slimModel = new PlayerModel(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    @Override
    public AvatarRenderState createRenderState() {
        return new AvatarRenderState();
    }

    @Override
    public void extractRenderState(StalkerEntity entity, AvatarRenderState state, float partialTick) {
        // Swap the field, NOT getModel(): LivingEntityRenderer#submit reads
        // `this.model` directly for both setupAnim and the geometry, and only
        // calls getModel() once. Overriding getModel() alone would animate one
        // model while drawing the other. extractRenderState runs before submit
        // each frame, so assigning here keeps the whole frame consistent.
        this.model = SettingsManager.current().slimArms ? slimModel : classicModel;

        super.extractRenderState(entity, state, partialTick);

        // AvatarRenderState defaults hide every overlay and leave `skin` null.
        // Vanilla only ever fills these in for real players, so we do it here.
        state.showHat = true;
        state.showJacket = true;
        state.showLeftSleeve = true;
        state.showRightSleeve = true;
        state.showLeftPants = true;
        state.showRightPants = true;
        state.showCape = false;
        state.isSpectator = false;
        state.skin = DefaultPlayerSkin.get(entity.getUUID()); // never leave this null
    }

    @Override
    public Identifier getTextureLocation(AvatarRenderState state) {
        return StalkerSkins.texture();
    }
}
