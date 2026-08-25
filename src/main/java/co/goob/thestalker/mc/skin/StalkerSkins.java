package co.goob.thestalker.mc.skin;

// ============================================================================
// CLIENT-ONLY. Watches config/thestalker/skins/ for ordinary Minecraft skin
// PNGs and uploads the chosen one as a dynamic texture for the renderer.
//
// Drop any 64x64 skin in the folder and pick it in the settings screen.
// Legacy 64x32 skins are converted on load (see toModern).
// ============================================================================

import co.goob.thestalker.TheStalkerMod;

import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class StalkerSkins {

    private StalkerSkins() {}

    /** Sentinel meaning "use the vanilla default skin". */
    public static final String DEFAULT = "(default)";

    private static Path dir;
    private static final List<String> available = new ArrayList<>();
    private static String currentName = DEFAULT;
    private static Identifier currentTexture = null;   // null -> vanilla default
    private static Identifier uploadedId = null;       // so we can release the old one

    public static void init(Path configDir) {
        dir = configDir.resolve("skins");
        try {
            Files.createDirectories(dir);
            Path readme = dir.resolve("README.txt");
            if (!Files.exists(readme)) {
                Files.writeString(readme, """
                        The Stalker - skins folder
                        ==========================

                        Drop ordinary Minecraft skin PNGs in this folder, then pick one in
                        the settings screen (default key: K) under "Appearance".

                          * 64x64 skins are the normal modern format and work as-is.
                          * HD skins (128x128, 256x256, ...) work too.
                          * Old 64x32 skins are converted automatically, but the arms and
                            legs are mirrored copies because that format has no separate
                            left limbs. Prefer a 64x64 skin if you have one.
                          * The outer "hat / jacket" overlay layer is rendered.

                        If a skin uses Alex-style 3px arms, turn on "Slim Arms (Alex)" in
                        the same settings screen -- that cannot be detected reliably from
                        the image alone.

                        Press Refresh in the settings screen after adding files; no restart
                        needed.
                        """);
            }
        } catch (Exception e) {
            System.err.println("[thestalker] could not create skins folder: " + e);
        }
        refresh();
    }

    public static Path folder() { return dir; }

    /** Rescan the folder. Cheap; safe to call from the settings screen. */
    public static void refresh() {
        available.clear();
        available.add(DEFAULT);
        if (dir == null || !Files.isDirectory(dir)) return;
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(Files::isRegularFile)
             .map(p -> p.getFileName().toString())
             .filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".png"))
             .sorted(Comparator.naturalOrder())
             .forEach(available::add);
        } catch (Exception e) {
            System.err.println("[thestalker] could not list skins: " + e);
        }
    }

    public static List<String> available() {
        if (available.isEmpty()) refresh();
        return List.copyOf(available);
    }

    public static String currentName() { return currentName; }

    /** Texture for the renderer; falls back to the vanilla default skin. */
    public static Identifier texture() {
        return currentTexture != null ? currentTexture : DefaultPlayerSkin.getDefaultTexture();
    }

    /**
     * Load and upload a skin. Must run on the render thread (GL upload).
     * @return true if the skin was applied
     */
    public static boolean select(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (name == null || DEFAULT.equals(name) || dir == null) {
            releaseCurrent(mc);
            currentName = DEFAULT;
            currentTexture = null;
            return true;
        }

        Path file = dir.resolve(name);
        // Keep the lookup inside the skins folder even if the name is odd.
        if (!file.normalize().startsWith(dir.normalize()) || !Files.isRegularFile(file)) {
            System.err.println("[thestalker] skin not found: " + name);
            return false;
        }

        NativeImage img;
        try (InputStream in = Files.newInputStream(file)) {
            img = NativeImage.read(in);
        } catch (Exception e) {
            System.err.println("[thestalker] could not read skin " + name + ": " + e);
            return false;
        }

        NativeImage finalImg;
        try {
            finalImg = toModern(img);
        } catch (Exception e) {
            System.err.println("[thestalker] unusable skin " + name + ": " + e.getMessage());
            img.close();
            return false;
        }
        if (finalImg != img) img.close();

        releaseCurrent(mc);
        Identifier id = Identifier.fromNamespaceAndPath(
                TheStalkerMod.MOD_ID, "skins/" + sanitize(name));
        mc.getTextureManager().register(id, new DynamicTexture(() -> "thestalker-skin", finalImg));
        uploadedId = id;
        currentTexture = id;
        currentName = name;
        System.out.println("[thestalker] skin applied: " + name
                + " (" + finalImg.getWidth() + "x" + finalImg.getHeight() + ")");
        return true;
    }

    private static void releaseCurrent(Minecraft mc) {
        if (uploadedId != null) {
            try { mc.getTextureManager().release(uploadedId); } catch (Exception ignored) {}
            uploadedId = null;
        }
    }

    /**
     * Accepts modern square skins as-is. Converts legacy 64x32 by copying the
     * sheet into the top half and mirroring the right arm/leg into the left
     * slots, which is the best that format allows.
     */
    private static NativeImage toModern(NativeImage src) {
        int w = src.getWidth(), h = src.getHeight();

        if (w == h && w % 64 == 0) return src;              // 64x64, 128x128, ...
        if (w == 64 && h == 32) {
            NativeImage out = new NativeImage(64, 64, true);
            for (int y = 0; y < 64; y++)
                for (int x = 0; x < 64; x++)
                    out.setPixel(x, y, 0);
            for (int y = 0; y < 32; y++)
                for (int x = 0; x < 64; x++)
                    out.setPixel(x, y, src.getPixel(x, y));
            // right leg (0,16 16x16) -> left leg (16,48); right arm (40,16 16x16) -> left arm (32,48)
            copyMirrored(src, out, 0, 16, 16, 48, 16, 16);
            copyMirrored(src, out, 40, 16, 32, 48, 16, 16);
            return out;
        }
        throw new IllegalArgumentException(
                "expected a 64x64 (or HD square) skin, got " + w + "x" + h);
    }

    private static void copyMirrored(NativeImage src, NativeImage dst,
                                     int sx, int sy, int dx, int dy, int w, int h) {
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                dst.setPixel(dx + x, dy + y, src.getPixel(sx + (w - 1 - x), sy + y));
    }

    /** Identifier paths allow only [a-z0-9_.-/]. */
    private static String sanitize(String name) {
        String s = name.toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            b.append((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '.' || c == '-' ? c : '_');
        }
        return b.toString();
    }
}
