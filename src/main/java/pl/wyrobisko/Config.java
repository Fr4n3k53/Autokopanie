package pl.wyrobisko;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class Config {
    public int width = 32, length = 25, height = 2, fixPercent = 15;
    public boolean toLeft = false, autoFix = true, outline = true, hud = true;
    public String fixCommand = "fix all";

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("wyrobisko.json");
    }

    public static Config load() {
        try {
            Config c = new Gson().fromJson(Files.readString(file()), Config.class);
            if (c != null) return c;
        } catch (Exception ignored) {
        }
        return new Config();
    }

    public void save() {
        try {
            Files.writeString(file(), new GsonBuilder().setPrettyPrinting().create().toJson(this));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
