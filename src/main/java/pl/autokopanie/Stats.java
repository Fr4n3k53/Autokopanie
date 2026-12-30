package pl.autokopanie;

import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Statystyki zapisywane między sesjami. */
public class Stats {
    public static class Session {
        public String date, sector;
        public int gained;
        public long seconds;
    }

    public Map<String, Long> totals = new LinkedHashMap<>();
    public List<Session> sessions = new ArrayList<>();

    private static Stats instance;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("autokopanie-stats.json");
    }

    public static Stats get() {
        if (instance == null) {
            try {
                instance = new Gson().fromJson(Files.readString(file()), Stats.class);
            } catch (Exception ignored) {
            }
            if (instance == null) instance = new Stats();
        }
        return instance;
    }

    public static void add(String sector, int gained, long seconds) {
        if (gained <= 0) return;
        Session s = new Session();
        s.date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM HH:mm"));
        s.sector = sector;
        s.gained = gained;
        s.seconds = seconds;
        get().totals.merge(sector, (long) gained, Long::sum);
        get().sessions.add(0, s);
        while (get().sessions.size() > 5) get().sessions.remove(get().sessions.size() - 1);
        save();
    }

    public static void clear() {
        instance = new Stats();
        save();
    }

    private static void save() {
        try {
            Files.writeString(file(), new Gson().toJson(get()));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
