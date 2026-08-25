package co.goob.thestalker.mc.ui;

// ============================================================================
// Vanilla-native settings screen. Extends OptionsSubScreen -- the same base
// Video/Controls use -- so the header, scrolling OptionsList, footer and Done
// button are stock behaviour rather than hand-drawn lookalikes.
// ============================================================================

import co.goob.thestalker.mc.config.Preset;
import co.goob.thestalker.mc.config.SettingsManager;
import co.goob.thestalker.mc.config.StalkerSettings;
import co.goob.thestalker.mc.skin.StalkerSkins;

import com.mojang.serialization.Codec;

import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class StalkerConfigScreen extends OptionsSubScreen {

    private final StalkerSettings draft;

    public StalkerConfigScreen(Screen lastScreen) {
        this(lastScreen, SettingsManager.current().copy());
    }

    public StalkerConfigScreen(Screen lastScreen, StalkerSettings initial) {
        super(lastScreen, Minecraft.getInstance().options,
                Component.translatable("thestalker.options.title"));
        this.draft = initial;
    }

    @Override
    protected void addOptions() {
        this.list.addBig(OptionInstance.createBoolean("thestalker.options.enabled",
                OptionInstance.cachedConstantTooltip(
                        Component.translatable("thestalker.options.enabled.tip")),
                draft.enabled, v -> draft.enabled = v));
        this.list.addBig(presetOption());

        this.list.addHeader(Component.translatable("thestalker.options.section.difficulty"));
        this.list.addSmall(
                percent("health", 50, 300, draft.healthPercent, v -> draft.healthPercent = v),
                percent("damage", 50, 300, draft.damagePercent, v -> draft.damagePercent = v));
        this.list.addSmall(
                percent("speed", 50, 200, draft.speedPercent, v -> draft.speedPercent = v),
                percentTip("ping", 50, 200, draft.pingPercent, v -> draft.pingPercent = v,
                        "thestalker.options.ping.tip"));

        this.list.addHeader(Component.translatable("thestalker.options.section.pacing"));
        this.list.addSmall(
                slider("first_spawn_day", 0, 14, draft.firstSpawnDay, v -> draft.firstSpawnDay = v),
                sliderTip("starting_tier", 1, 7, draft.startingTier, v -> draft.startingTier = v,
                        "thestalker.options.starting_tier.tip"));
        this.list.addSmall(
                sliderTip("sneak_radius", 5, 48, draft.sneakHideRadius, v -> draft.sneakHideRadius = v,
                        "thestalker.options.sneak_radius.tip"),
                slider("grace", 0, 60, draft.graceSeconds, v -> draft.graceSeconds = v));
        this.list.addSmall(
                slider("spawn_min", 24, 200, draft.spawnMinDistance, v -> draft.spawnMinDistance = v),
                slider("spawn_max", 34, 260, draft.spawnMaxDistance, v -> draft.spawnMaxDistance = v));

        this.list.addHeader(Component.translatable("thestalker.options.section.behaviour"));
        this.list.addSmall(
                sliderTip("max_fall", 3, 24, draft.maxFallBlocks, v -> draft.maxFallBlocks = v,
                        "thestalker.options.max_fall.tip"),
                sliderTip("retreat", 0, 60, draft.retreatPercent, v -> draft.retreatPercent = v,
                        "thestalker.options.retreat.tip"));
        this.list.addSmall(
                OptionInstance.createBoolean("thestalker.options.break_doors",
                        OptionInstance.cachedConstantTooltip(
                                Component.translatable("thestalker.options.break_doors.tip")),
                        draft.breakDoors, v -> draft.breakDoors = v));

        this.list.addHeader(Component.translatable("thestalker.options.section.appearance"));
        this.list.addBig(skinOption());
        this.list.addSmall(
                OptionInstance.createBoolean("thestalker.options.slim_arms",
                        OptionInstance.cachedConstantTooltip(
                                Component.translatable("thestalker.options.slim_arms.tip")),
                        draft.slimArms, v -> draft.slimArms = v));
        // A real button, not a toggle: rescanning is an action, and an ON/OFF
        // control for it would read as a setting that does nothing.
        Button rescan = Button.builder(Component.translatable("thestalker.options.rescan"), b -> {
            StalkerSkins.refresh();
            if (this.minecraft != null) {
                this.minecraft.setScreen(new StalkerConfigScreen(this.lastScreen, draft));
            }
        }).width(150).build();
        rescan.setTooltip(Tooltip.create(Component.translatable("thestalker.options.rescan.tip")));
        this.list.addSmall(List.of((net.minecraft.client.gui.components.AbstractWidget) rescan));

        this.list.addHeader(Component.translatable("thestalker.options.section.rules"));
        this.list.addSmall(
                OptionInstance.createBoolean("thestalker.options.theft",
                        OptionInstance.cachedConstantTooltip(
                                Component.translatable("thestalker.options.theft.tip")),
                        draft.theftEnabled, v -> draft.theftEnabled = v),
                slider("steal_count", 0, 5, draft.stealCount, v -> draft.stealCount = v));
        this.list.addSmall(
                OptionInstance.createBoolean("thestalker.options.block_breaking",
                        OptionInstance.cachedConstantTooltip(
                                Component.translatable("thestalker.options.block_breaking.tip")),
                        draft.blockBreakingEnabled, v -> draft.blockBreakingEnabled = v),
                OptionInstance.createBoolean("thestalker.options.apex_ends",
                        OptionInstance.cachedConstantTooltip(
                                Component.translatable("thestalker.options.apex_ends.tip")),
                        draft.apexEndsChallenge, v -> draft.apexEndsChallenge = v));
    }

    // ---- option builders ----

    /** Cycles named presets; picking one reloads the screen with its values shown. */
    private OptionInstance<String> presetOption() {
        List<String> ids = new ArrayList<>();
        for (Preset p : SettingsManager.presets()) ids.add(p.id);
        ids.add(StalkerSettings.CUSTOM);
        if (!ids.contains(draft.preset)) draft.preset = StalkerSettings.CUSTOM;

        return new OptionInstance<>(
                "thestalker.options.preset",
                id -> Tooltip.create(Component.literal(describe(id))),
                (caption, id) -> Component.translatable("options.generic_value", caption,
                        Component.literal(displayName(id))),
                new OptionInstance.Enum<>(ids, Codec.STRING),
                draft.preset,
                id -> {
                    if (StalkerSettings.CUSTOM.equals(id)) return; // a state, not a choice
                    Preset p = SettingsManager.presetById(id);
                    if (p != null && this.minecraft != null) {
                        StalkerSettings next = p.settings.copy();
                        next.skin = draft.skin;        // never let a preset change the skin
                        next.slimArms = draft.slimArms;
                        this.minecraft.setScreen(new StalkerConfigScreen(this.lastScreen, next));
                    }
                });
    }

    /** Cycles whatever PNGs are sitting in config/thestalker/skins/. */
    private OptionInstance<String> skinOption() {
        List<String> skins = new ArrayList<>(StalkerSkins.available());
        if (!skins.contains(draft.skin)) {
            // The chosen file was deleted or renamed since last launch.
            skins.add(draft.skin);
        }
        return new OptionInstance<>(
                "thestalker.options.skin",
                OptionInstance.cachedConstantTooltip(
                        Component.translatable("thestalker.options.skin.tip")),
                (caption, name) -> Component.translatable("options.generic_value", caption,
                        Component.literal(name)),
                new OptionInstance.Enum<>(skins, Codec.STRING),
                draft.skin,
                name -> {
                    draft.skin = name;
                    StalkerSkins.select(name);   // apply immediately so it is visible
                });
    }

    private static String displayName(String id) {
        if (StalkerSettings.CUSTOM.equals(id)) return "Custom";
        Preset p = SettingsManager.presetById(id);
        return p == null ? id : p.name;
    }

    private static String describe(String id) {
        if (StalkerSettings.CUSTOM.equals(id)) return "Your own tuning. Adjust anything below.";
        Preset p = SettingsManager.presetById(id);
        return p == null ? "" : p.description;
    }

    private OptionInstance<Integer> slider(String key, int min, int max, int initial,
                                           Consumer<Integer> set) {
        return new OptionInstance<>("thestalker.options." + key,
                OptionInstance.noTooltip(),
                (caption, value) -> Component.translatable("options.generic_value", caption, value),
                new OptionInstance.IntRange(min, max), initial, set);
    }

    private OptionInstance<Integer> sliderTip(String key, int min, int max, int initial,
                                              Consumer<Integer> set, String tipKey) {
        return new OptionInstance<>("thestalker.options." + key,
                OptionInstance.cachedConstantTooltip(Component.translatable(tipKey)),
                (caption, value) -> Component.translatable("options.generic_value", caption, value),
                new OptionInstance.IntRange(min, max), initial, set);
    }

    private OptionInstance<Integer> percent(String key, int min, int max, int initial,
                                            Consumer<Integer> set) {
        return new OptionInstance<>("thestalker.options." + key,
                OptionInstance.noTooltip(),
                (caption, value) -> Component.translatable("options.percent_value", caption, value),
                new OptionInstance.IntRange(min, max), initial, set);
    }

    private OptionInstance<Integer> percentTip(String key, int min, int max, int initial,
                                               Consumer<Integer> set, String tipKey) {
        return new OptionInstance<>("thestalker.options." + key,
                OptionInstance.cachedConstantTooltip(Component.translatable(tipKey)),
                (caption, value) -> Component.translatable("options.percent_value", caption, value),
                new OptionInstance.IntRange(min, max), initial, set);
    }

    // ---- footer: Reset + Done, laid out the vanilla way ----

    @Override
    protected void addFooter() {
        LinearLayout row = LinearLayout.horizontal().spacing(8);
        row.addChild(Button.builder(Component.translatable("controls.reset"), b -> {
            if (this.minecraft != null) {
                Preset classic = SettingsManager.presetById("CLASSIC");
                StalkerSettings reset =
                        classic != null ? classic.settings.copy() : new StalkerSettings();
                reset.skin = draft.skin;               // Reset is for difficulty, not looks
                reset.slimArms = draft.slimArms;
                this.minecraft.setScreen(new StalkerConfigScreen(this.lastScreen, reset));
            }
        }).width(150).build());
        row.addChild(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).width(150).build());
        this.layout.addToFooter(row);
    }

    @Override
    public void onClose() {
        // Commit on exit: label the preset, persist, then re-derive live config.
        SettingsManager.set(draft);
        SettingsManager.save();
        SettingsManager.apply();
        super.onClose();
    }
}
