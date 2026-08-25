package co.goob.thestalker.mc;

// ============================================================================
// ADAPTER FILE — threat HUD. Singleplayer shortcut: reads the integrated
// server's Controller directly (same pattern as PaceKeeper's HUD).
// ============================================================================

import co.goob.thestalker.TheStalkerMod;
import co.goob.thestalker.core.StalkerBrain;
import co.goob.thestalker.core.StalkerState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Top-right widget:  THE STALKER  T3   ███░  HUNTING   (holds 2 of your items)
 * Band colors: DORMANT gray, ROAMING yellow, HUNTING orange, NEARBY red.
 * The player always knows the danger level — cheap-shot-proofing is a core rail.
 */
public final class StalkerHud {

    private StalkerHud() {}

    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        if (mc.getSingleplayerServer() == null) return; // singleplayer-only by design
        var controller = TheStalkerMod.controller();
        if (controller == null || controller.brain() == null) return;
        if (!controller.enabled()) return;   // master switch off: no widget at all

        StalkerState state = controller.state();
        if (state.defeated) return;

        StalkerBrain.ThreatBand band = state.hudBand;
        if (band == null) return; // transient field: null until the first brain tick after a load
        int color = switch (band) {
            case DORMANT -> 0xFF9E9E9E;
            case ROAMING -> 0xFFE8C547;
            case HUNTING -> 0xFFFF8C00;
            case NEARBY -> 0xFFFF3030;
        };
        String label = switch (band) {
            case DORMANT -> "dormant";
            case ROAMING -> "roaming";
            case HUNTING -> "HUNTING";
            case NEARBY -> "RIGHT BEHIND YOU";
        };

        int screenW = g.guiWidth();
        int x = screenW - 122;
        int y = 8;

        g.fill(x - 4, y - 3, screenW - 4, y + 24, 0x88000000);
        g.text(mc.font, "THE STALKER  T" + state.tier, x, y, 0xFFFFFFFF, true);

        int filled = switch (band) { case DORMANT -> 1; case ROAMING -> 2; case HUNTING -> 3; case NEARBY -> 4; };
        for (int i = 0; i < 4; i++) {
            int bx = x + i * 12;
            g.fill(bx, y + 11, bx + 10, y + 16, i < filled ? color : 0xFF333333);
        }
        g.text(mc.font, label, x + 52, y + 10, color, true);

        if (!state.stolenItems.isEmpty()) {
            g.text(mc.font, "holds " + state.stolenItems.size() + " of your items",
                    x, y + 19, 0xFFFF6060, true);
        }
    }
}
