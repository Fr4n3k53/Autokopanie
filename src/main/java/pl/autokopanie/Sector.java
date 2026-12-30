package pl.autokopanie;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Set;

/** Sektory: kopany blok i przedmioty, które z niego wypadają (pierwszy to główny drop). */
public record Sector(String key, String name, String block, List<String> drops) {
    private static Sector s(String key, String name, String block, String... drops) {
        return new Sector(key, name, "minecraft:" + block,
                drops.length == 0 ? List.of("minecraft:" + block)
                        : java.util.Arrays.stream(drops).map(d -> "minecraft:" + d).toList());
    }

    public static final List<Sector> ALL = List.of(
            s("A", "Oak Log", "oak_log"),
            s("B", "Stone", "stone", "cobblestone", "stone"),
            s("C", "Gravel", "gravel", "gravel", "flint"),
            s("D", "Soul Soil", "soul_soil"),
            s("E", "Resin Bricks", "resin_bricks"),
            s("F", "Pumpkin", "pumpkin"),
            s("G", "Hay Bale", "hay_block"),
            s("H", "Netherrack", "netherrack"),
            s("I", "Red Sandstone", "red_sandstone"),
            s("J", "Prismarine", "prismarine"),
            s("K", "Purpur Block", "purpur_block"),
            s("L", "Smooth Sandstone", "smooth_sandstone"),
            s("M", "Bricks", "bricks"),
            s("N", "Waxed Copper Block", "waxed_copper_block"),
            s("O", "Nether Quartz", "nether_quartz_ore", "quartz", "nether_quartz_ore"),
            s("P", "Lapis Block", "lapis_block"),
            s("Q", "Gold Block", "gold_block"),
            s("R", "Deepslate Tiles", "deepslate_tiles"),
            s("S", "Polished Deepslate", "polished_deepslate"),
            s("T", "Raw Gold", "deepslate_gold_ore", "raw_gold", "deepslate_gold_ore"),
            s("U", "Coal Block", "coal_block"),
            s("V", "Redstone Block", "redstone_block"),
            s("X", "Iron Block", "iron_block"),
            s("Y", "Emerald Block", "emerald_block"),
            s("Z", "Diamond Block", "diamond_block"),
            s("P2", "End Stone Bricks", "end_stone_bricks"),
            s("P10", "Ancient Debris", "ancient_debris"));

    /** Wybrany sektor; "*" oznacza własne ID przedmiotu z zakładki Komendy. */
    public static Sector current() {
        Config c = AutoKopanie.config;
        for (Sector sector : ALL) if (sector.key.equals(c.sector)) return sector;
        return new Sector("*", "Własny", c.item, List.of(c.item));
    }

    public Set<String> dropSet() {
        return Set.copyOf(drops);
    }

    public static ItemStack stack(String id) {
        Identifier parsed = Identifier.tryParse(id);
        if (parsed == null) return ItemStack.EMPTY;
        return BuiltInRegistries.ITEM.getOptional(parsed).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }
}
