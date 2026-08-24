package co.goob.thestalker.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Gson save/load of StalkerState to a JSON file inside the world directory. */
public final class Persistence {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private Persistence() {}

    public static StalkerState load(Path file) {
        try {
            if (Files.exists(file)) {
                StalkerState s = GSON.fromJson(Files.readString(file), StalkerState.class);
                if (s != null) {
                    if (s.ledger == null) s.ledger = new AdaptationLedger();
                    s.mode = StalkerMode.DORMANT; // never resume mid-hunt on load
                    return s;
                }
            }
        } catch (Exception e) {
            System.err.println("[thestalker] state load failed, starting fresh: " + e);
        }
        return new StalkerState();
    }

    public static void save(Path file, StalkerState state) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(state));
        } catch (IOException e) {
            System.err.println("[thestalker] state save failed: " + e);
        }
    }
}
