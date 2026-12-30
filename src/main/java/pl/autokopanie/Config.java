package pl.autokopanie;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;

public class Config {
    public boolean tunnel = true, enderChest = true, unload = true, feed = true, fix = true, hud = true;
    public int theme = 0, hudCorner = 0, dropDepth = 7, corridor = 32, maxLane = 32, fixMinutes = 5, threshold = 60;
    public String item = "minecraft:raw_gold";
    public String chestBlock = "minecraft:waxed_copper_chest";
    public String cmdEc = "ec", cmdPlot = "p h", cmdSetHome = "sethome kopalnia",
            cmdHome = "home kopalnia", cmdDelHome = "delhome kopalnia", cmdFix = "fix all", cmdFeed = "feed";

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
