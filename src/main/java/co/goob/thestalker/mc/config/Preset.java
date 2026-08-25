package co.goob.thestalker.mc.config;

// Data-only view of one entry in presets.json.

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

public final class Preset {
    @SerializedName("id") public String id = "CLASSIC";
    @SerializedName("name") public String name = "Classic";
    @SerializedName("description") public String description = "";
    @SerializedName("settings") public StalkerSettings settings = new StalkerSettings();

    private static final class Wrapper { List<Preset> presets; }

    /**
     * @return presets in file order; never null, never empty (falls back to CLASSIC).
     * Appearance is deliberately not part of preset data -- switching challenge
     * preset must never change the skin the player picked.
     */
    public static List<Preset> load(Reader json) {
        Wrapper w = new Gson().fromJson(json, Wrapper.class);
        List<Preset> out = new ArrayList<>();
        if (w != null && w.presets != null) {
            for (Preset p : w.presets) {
                if (p != null && p.id != null && !StalkerSettings.CUSTOM.equals(p.id)) {
                    if (p.settings == null) p.settings = new StalkerSettings();
                    p.settings.preset = p.id;
                    p.settings.clampSpawnDistances();
                    out.add(p);
                }
            }
        }
        if (out.isEmpty()) out.add(new Preset());
        return out;
    }
}
