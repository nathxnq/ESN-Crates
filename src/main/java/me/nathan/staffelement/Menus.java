package me.nathan.staffelement;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;

final class Menus implements Listener {
    static final class Menu implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, Runnable> actions = new HashMap<>();
        @Override public Inventory getInventory() { return inventory; }
        void set(int slot, ItemStack item, Runnable action) {
            inventory.setItem(slot, item);
            if (action != null) actions.put(slot, action);
        }
    }

    private final StaffElement plugin;

    Menus(StaffElement plugin) { this.plugin = plugin; }

    private Menu create(String title) {
        Menu m = new Menu();
        m.inventory = Bukkit.createInventory(m, 45, StaffElement.text(title));
        return m;
    }

    void main(Player p) {
        Menu m = create("&5Staff Element &8| Guide");
        int slot = 10;
        for (Element e : Element.values()) {
            m.set(slot, plugin.item(Material.HEART_OF_THE_SEA, "gem_" + e.id() + "_3", e.title,
                    "&7" + String.join(", ", e.abilities), "&eClick for details"), () -> element(p, e));
            slot += 2;
        }
        StaffElement.Data d = plugin.data(p);
        m.set(29, plugin.item(Material.BOOK, "icon_recipes", "&dCrafting Guides", "&7Dust, gems and repairs"), () -> recipeList(p));
        m.set(33, plugin.item(Material.NETHER_STAR, "icon_info", "&aYour Staff",
                "&7Element: " + (d.element == null ? "None" : d.element.title),
                "&7Level: " + d.level, "&7XP: " + d.xp + (d.level == 1 || d.level == 2
                        ? "/" + plugin.getConfig().getInt(d.level == 1 ? "xp.level2" : "xp.level3") : "")), null);
        p.openInventory(m.inventory);
    }

    private void element(Player p, Element e) {
        Menu m = create(e.title + " Element");
        String[] controls = {"Right-click", "Sneak + right-click", "Double right-click (ultimate)"};
        String[][] about = {
                {"Fires a flame projectile at the target. A hit also sets the target on fire.", "Creates a ring of flames around you, damaging and knocking back nearby enemies.", "Targets the block you are looking at and repeatedly calls down bursts of fire and lava around it."},
                {"Fires a water projectile that damages and pushes the target away.", "Heals you and nearby scoreboard teammates. It does not damage enemies.", "Sends a forward-moving tidal wave that damages and knocks back enemies in its path."},
                {"Fires a gust that damages and pushes the target backwards.", "Dashes you in the direction you are looking and briefly gives Slow Falling.", "Creates a tornado at the block you are looking at, lifting and damaging nearby enemies."},
                {"Throws a stone projectile that damages and pushes the target.", "Grants temporary Resistance and Absorption to help you survive incoming damage.", "Creates a series of earthquakes around you, damaging and knocking back nearby enemies."}};
        for (int i = 0; i < 3; i++) {
            String path = "abilities." + e.id() + "." + i;
            m.set(11 + i * 2, plugin.item(e.ingredient, null, "&e" + e.abilities[i],
                    "&bHow to use: &f" + controls[i],
                    "&7" + about[e.ordinal()][i],
                    "&7Base damage: &c" + plugin.getConfig().getDouble(path + ".damage") + " half-hearts",
                    "&7Cooldown: &b" + plugin.getConfig().getLong(path + ".cooldown") + " seconds",
                    "&7Damage increases with gem level (1: 100%, 2: 120%, 3: 140%)."), null);
        }
        m.set(29, plugin.item(Material.GRASS_BLOCK, null, "&aEnvironment boost", "&7" + e.environment,
                "&7Boosts ability damage, less against players"), null);
        m.set(31, plugin.gem(e, 3, 0), () -> recipe(p, "gem_" + e.id()));
        m.set(33, plugin.item(Material.CRAFTING_TABLE, "icon_recipes", "&dGem recipe"), () -> recipe(p, "gem_" + e.id()));
        m.set(40, plugin.item(Material.ARROW, null, "&7Back"), () -> main(p));
        p.openInventory(m.inventory);
    }

    void recipeList(Player p) {
        Menu m = create("&5Crafting Guides");
        int slot = 10;
        for (String id : plugin.recipes.keySet()) {
            m.set(slot++, plugin.item(Material.PAPER, "icon_recipes", "&e" + id.replace('_', ' ')), () -> recipe(p, id));
        }
        m.set(40, plugin.item(Material.ARROW, null, "&7Back"), () -> main(p));
        p.openInventory(m.inventory);
    }

    private void recipe(Player p, String id) {
        Menu m = create("&5Recipe: " + id.replace('_', ' '));
        ItemStack[] grid = plugin.recipes.get(id);
        for (int i = 0; i < 9; i++) m.set(3 + i % 3 + i / 3 * 9, grid[i], null);
        ItemStack result = id.equals("mystic_dust") ? plugin.dust(2)
                : id.startsWith("repair") ? plugin.repair(id.equals("repair1") ? 1 : 2)
                : plugin.gem(Element.parse(id.substring(4)), 1, 0);
        m.set(16, result, null);
        m.set(40, plugin.item(Material.ARROW, null, "&7Back"), () -> recipeList(p));
        p.openInventory(m.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        Runnable action = m.actions.get(e.getRawSlot());
        if (action != null) Bukkit.getScheduler().runTask(plugin, action);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}
