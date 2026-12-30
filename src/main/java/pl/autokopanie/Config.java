package pl.autokopanie;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;

public class Config {
    public boolean tunnel = true, phase1 = true, phase2 = true, startRight = false, sneak = true;
    public boolean enderChest = true, unload = true, hud = true, graph = true, sounds = true, notices = true;
    public String sector = "T";
    public int theme = 0, hudCorner = 0;
    public int dropDepth = 7, corridor = 32, maxLane = 32;
    public int noGainMs = 750, warmupTicks = 30, stepTicks = 6, settleTicks = 4, laneWidth = 1;
    public int stopMinutes = 0, stopItems = 0, stopDurability = 0;
    public int unloadRadius = 10, chestCooldownMin = 10;
    public String item = "minecraft:raw_gold";
    public String chestBlock = "minecraft:waxed_copper_chest";
    public String cmdEc = "ec", cmdPlot = "p h", cmdSetHome = "sethome kopalnia",
            cmdHome = "home kopalnia", cmdDelHome = "delhome kopalnia";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("autokopanie.json");
    }

    public static Config load() {
        try {
            Config c = GSON.fromJson(Files.readString(file()), Config.class);
            if (c != null) return c;
        } catch (Exception ignored) {
        }
        Config c = new Config();
        c.save();
        return c;
    }

    public void save() {
        try {
            Files.writeString(file(), GSON.toJson(this));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
