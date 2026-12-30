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
    public int theme = 0;
    public float hudX = 0, hudY = 0;
    // kierunki: dir1 0-3 = N,E,S,W, 4 = gdzie patrzę; dir2 0 = w prawo od etapu 1, 1-4 = N,E,S,W; tunnelDir jak dir1
    public int dir1 = 0, dir2 = 0, tunnelDir = 4;
    public boolean tunnelRight = false, corner = true, sideLeft2 = false;
    public int after2 = 3; // po etapie 2: 0 = wracaj pasami, 1 = stop, 2 = od etapu 1, 3 = całość od nowa
    public int tunnelWidth = 2, tunnelHeight = 2, depth = 32;
    public int pitch1 = 15, pitch2 = -90, stepBlocks = 0, lanes1 = 0, lanes2 = 0;
    public int dropDepth = 7, corridor = 32, maxLane = 32;
    public int noGainMs = 750, warmupTicks = 30, stepTicks = 6, settleTicks = 4, laneWidth = 1;
    public int stopMinutes = 0, stopItems = 0, stopDurability = 0;
    public boolean alwaysCooldown = true, bedrockCheck = true, ladderTurn = true;
    public boolean skipFull = false, safety = true, radar = true, trail = true;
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

    private static Path profile(int n) {
        return FabricLoader.getInstance().getConfigDir().resolve("autokopanie-profil-" + n + ".json");
    }

    public void saveProfile(int n) {
        try {
            Files.writeString(profile(n), GSON.toJson(this));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static Config read(Path path) {
        try {
            return GSON.fromJson(Files.readString(path), Config.class);
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean loadProfile(int n) {
        Config c = read(profile(n));
        if (c == null) return false;
        AutoKopanie.config = c;
        c.save();
        return true;
    }

    public static String profileInfo(int n) {
        Config c = read(profile(n));
        return c == null ? "pusty" : "sektor " + c.sector;
    }

    public void save() {
        try {
            Files.writeString(file(), GSON.toJson(this));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
