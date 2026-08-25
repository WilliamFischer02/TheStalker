package co.goob.thestalker;

// ============================================================================
// Main entrypoint — registration + event wiring. ADAPTER-NOTE markers flag
// the spots most likely to need reconciliation against the exact 26.x APIs.
// ============================================================================

import co.goob.thestalker.core.Rules;
import co.goob.thestalker.core.TierTable;
import co.goob.thestalker.mc.Controller;
import co.goob.thestalker.mc.config.Preset;
import co.goob.thestalker.mc.config.SettingsManager;
import co.goob.thestalker.mc.StalkerEntity;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class TheStalkerMod implements ModInitializer {

    public static final String MOD_ID = "thestalker";
    public static EntityType<StalkerEntity> STALKER;
    private static Controller CONTROLLER;

    public static Controller controller() { return CONTROLLER; }

    @Override
    public void onInitialize() {
        Rules rules = loadJson("rules.json", Rules::load, new Rules());
        TierTable tiers = loadJson("tiers.json", TierTable::load, null);
        if (tiers == null) throw new IllegalStateException("[thestalker] tiers.json failed to load");
        CONTROLLER = new Controller(rules, tiers);

        // Settings layer: rules.json/tiers.json stay the authored base; the
        // screen's knobs are re-derived on top of a fresh reload every apply.
        SettingsManager.init(
                FabricLoader.getInstance().getConfigDir().resolve(MOD_ID).resolve("settings.json"),
                loadJson("presets.json", Preset::load, new ArrayList<Preset>()),
                () -> loadJson("rules.json", Rules::load, new Rules()),
                () -> loadJson("tiers.json", TierTable::load, null),
                applied -> {
                    CONTROLLER.setBehaviour(applied.maxFallBlocks(),
                            applied.breakDoors(), applied.retreatPercent(),
                            applied.enabled());
                    CONTROLLER.applyConfig(applied.rules(), applied.tiers(),
                            applied.startingTier());
                });
        SettingsManager.apply();

        // ---- entity registration ----
        // ADAPTER-NOTE: 26.x EntityType.Builder#build takes the ResourceKey; older
        // takes a String. Keep whichever variant compiles; sizes are w=0.6 h=1.95.
        Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, "stalker");
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id);
        STALKER = Registry.register(BuiltInRegistries.ENTITY_TYPE, id,
                EntityType.Builder.<StalkerEntity>of(StalkerEntity::new, MobCategory.MONSTER)
                        .sized(0.6f, 1.95f)
                        .build(key));
        FabricDefaultAttributeRegistry.register(STALKER, StalkerEntity.createStalkerAttributes());

        // ---- lifecycle + tick ----
        ServerLifecycleEvents.SERVER_STARTED.register(CONTROLLER::onServerStarted);
        // Runs after the controller has loaded state, so starting-tier can apply.
        ServerLifecycleEvents.SERVER_STARTED.register(srv -> SettingsManager.apply());
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> CONTROLLER.onServerStopping());
        ServerTickEvents.END_SERVER_TICK.register(CONTROLLER::tick);

        // ---- deaths ----
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof StalkerEntity s) {
                CONTROLLER.onStalkerDeath(s);
            } else if (entity instanceof ServerPlayer p
                    && source.getEntity() instanceof StalkerEntity) {
                CONTROLLER.onPlayerKilledByStalker(p);
            }
        });
        // ADAPTER-NOTE: if AFTER_DEATH ordering makes steal-before-drop unreliable,
        // switch the player branch to ServerPlayerEvents.ALLOW_DEATH (runs pre-drop).
        ServerPlayerEvents.AFTER_RESPAWN.register((oldP, newP, alive) ->
                CONTROLLER.onPlayerRespawned(newP.level().getGameTime()));

        // ---- commands: /stalker status|spawn|despawn|reset|tier <n> ----
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) ->
            dispatcher.register(Commands.literal("stalker")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)) // 26.x: int levels -> PermissionCheck
                .then(Commands.literal("status").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(CONTROLLER.cmdStatus()), false);
                    return 1;
                }))
                .then(Commands.literal("spawn").executes(ctx -> {
                    CONTROLLER.cmdForceSpawnNow();
                    ctx.getSource().sendSuccess(() -> Component.literal("Stalker respawn timer cleared — it comes now."), false);
                    return 1;
                }))
                .then(Commands.literal("despawn").executes(ctx -> {
                    CONTROLLER.cmdDespawn((ServerLevel) ctx.getSource().getLevel());
                    return 1;
                }))
                .then(Commands.literal("reset").executes(ctx -> {
                    CONTROLLER.cmdReset();
                    ctx.getSource().sendSuccess(() -> Component.literal("Stalker state wiped: Tier 1, no perks, no memory."), false);
                    return 1;
                }))
                .then(Commands.literal("settings").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(cmdSettings()), false);
                    return 1;
                }))
                .then(Commands.literal("preset").then(Commands.argument("id", StringArgumentType.word())
                    .suggests((ctx, builder) -> {
                        List<String> ids = new ArrayList<>();
                        for (Preset p : SettingsManager.presets()) ids.add(p.id);
                        return SharedSuggestionProvider.suggest(ids, builder);
                    })
                    .executes(ctx -> {
                        String presetId = StringArgumentType.getString(ctx, "id");
                        if (!SettingsManager.selectPreset(presetId)) {
                            ctx.getSource().sendFailure(Component.literal("No such preset: " + presetId));
                            return 0;
                        }
                        SettingsManager.save();
                        SettingsManager.apply();
                        ctx.getSource().sendSuccess(() -> Component.literal(cmdSettings()), true);
                        return 1;
                    })))
                .then(Commands.literal("tier").then(Commands.argument("n", IntegerArgumentType.integer(1))
                    .executes(ctx -> {
                        CONTROLLER.cmdSetTier(IntegerArgumentType.getInteger(ctx, "n"));
                        ctx.getSource().sendSuccess(() -> Component.literal(CONTROLLER.cmdStatus()), false);
                        return 1;
                    })))));
    }

    /** One-line summary of the active challenge settings. */
    private static String cmdSettings() {
        var s = SettingsManager.current();
        return "Preset: " + s.preset
                + " | hp " + s.healthPercent + "% dmg " + s.damagePercent + "% spd " + s.speedPercent + "%"
                + " | search " + s.pingPercent + "%"
                + " | day " + s.firstSpawnDay + " startTier " + s.startingTier
                + " | sneak " + s.sneakHideRadius + " grace " + s.graceSeconds + "s"
                + " | steal " + (s.theftEnabled ? s.stealCount : 0)
                + " | breaking " + (s.blockBreakingEnabled ? "on" : "off")
                + " | apexEnds " + (s.apexEndsChallenge ? "on" : "off");
    }

    /** Bundled asset with config-dir override: config/thestalker/<name> wins. */
    private static <T> T loadJson(String name, java.util.function.Function<Reader, T> parser, T fallback) {
        try {
            Path override = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID).resolve(name);
            if (Files.exists(override)) {
                try (Reader r = Files.newBufferedReader(override)) { return parser.apply(r); }
            }
            var in = TheStalkerMod.class.getResourceAsStream("/assets/" + MOD_ID + "/config/" + name);
            if (in != null) {
                try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) { return parser.apply(r); }
            }
        } catch (Exception e) {
            System.err.println("[thestalker] failed loading " + name + ": " + e);
        }
        return fallback;
    }

    // ---- small registry helpers used by adapters ----
    public static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    public static ItemStack stackFor(String id) {
        var item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(id));
        return item.map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    public static String blockId(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }
}
