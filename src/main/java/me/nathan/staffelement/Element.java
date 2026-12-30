package me.nathan.staffelement;

import org.bukkit.Material;

public enum Element {
    FIRE("&cFire", Material.BLAZE_POWDER, "Fireball", "Flame Burst", "Inferno", "Nether or near lava"),
    WATER("&9Water", Material.PRISMARINE_SHARD, "Water Blast", "Healing Wave", "Tidal Wave", "Oceans, rivers, underwater"),
    AIR("&fAir", Material.FEATHER, "Wind Blast", "Air Dash", "Tornado", "Y 120+, mountains, thunderstorms"),
    EARTH("&2Earth", Material.MOSSY_COBBLESTONE, "Rock Throw", "Stone Shield", "Earthquake", "Caves, underground, mountains");

    public final String title, environment;
    public final Material ingredient;
    public final String[] abilities;

    Element(String title, Material ingredient, String a, String b, String c, String environment) {
        this.title = title;
        this.ingredient = ingredient;
        this.abilities = new String[]{a, b, c};
        this.environment = environment;
    }

    public String id() { return name().toLowerCase(); }

    public static Element parse(String s) {
        for (Element e : values()) if (e.name().equalsIgnoreCase(s)) return e;
        return null;
    }
}
