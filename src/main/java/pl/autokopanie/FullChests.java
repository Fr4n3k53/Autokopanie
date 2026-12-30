package pl.autokopanie;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** Skrzynie zapełnione do końca. Lista zostaje po restarcie gry. */
public final class FullChests {
    private static Set<String> set;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("autokopanie-pelne.json");
    }

    private static synchronized Set<String> set() {
        if (set == null) {
            try {
                set = new Gson().fromJson(Files.readString(file()), new TypeToken<HashSet<String>>() {}.getType());
            } catch (Exception ignored) {
            }
            if (set == null) set = new HashSet<>();
        }
        return set;
    }

    public static synchronized boolean contains(BlockPos p) { return set().contains(p.toShortString()); }

    public static synchronized int size() { return set().size(); }

    public static synchronized void add(BlockPos p) {
        if (set().add(p.toShortString())) save();
    }

    public static synchronized void clear() {
        set().clear();
        save();
    }

    private static void save() {
        try {
            Files.writeString(file(), new Gson().toJson(set));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
