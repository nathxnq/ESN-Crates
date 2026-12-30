package me.nathan.staffelement;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

public final class StaffElement extends JavaPlugin {

    /** A player's attached gem. This, not the item, is the source of truth. */
    public static final class Data {
        Element element;
        int level, xp, owedDust;
    }

    final Map<UUID, Data> data = new HashMap<>();
    final Map<String, ItemStack[]> recipes = new LinkedHashMap<>();
    final Set<UUID> animating = new HashSet<>();
    final Set<org.bukkit.entity.Entity> displays = new HashSet<>();
    NamespacedKey ownerKey, idKey, gemKey, levelKey, xpKey;
    Menus menus;
    private File dataFile;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ownerKey = new NamespacedKey(this, "owner");
        idKey = new NamespacedKey(this, "id");
        gemKey = new NamespacedKey(this, "gem");
        levelKey = new NamespacedKey(this, "level");
        xpKey = new NamespacedKey(this, "xp");
        dataFile = new File(getDataFolder(), "data.yml");
        load();
        registerRecipes();
        menus = new Menus(this);
        Abilities abilities = new Abilities(this);
        getServer().getPluginManager().registerEvents(menus, this);
        getServer().getPluginManager().registerEvents(new Listeners(this, abilities), this);
        Bukkit.getScheduler().runTaskTimer(this, () -> Bukkit.getOnlinePlayers().forEach(this::ensureTrident), 20, 100);
        Bukkit.getScheduler().runTaskTimer(this, this::save, 1200, 1200);
        getLogger().info("Staff Element enabled - Made by Nathan");
    }

    @Override
    public void onDisable() {
        displays.forEach(org.bukkit.entity.Entity::remove);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menus.Menu) p.closeInventory();
        }
        save();
    }

    Data data(Player p) { return data.computeIfAbsent(p.getUniqueId(), k -> new Data()); }

    private void load() {
        if (!dataFile.exists()) return;
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(dataFile);
        } catch (Exception ex) {
            throw new IllegalStateException("data.yml is damaged. Fix or restore it before starting.", ex);
        }
        for (String key : y.getKeys(false)) {
            Data d = new Data();
            d.element = Element.parse(y.getString(key + ".element", ""));
            d.level = y.getInt(key + ".level");
            d.xp = y.getInt(key + ".xp");
            d.owedDust = y.getInt(key + ".owed-dust");
            data.put(UUID.fromString(key), d);
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        data.forEach((id, d) -> {
            y.set(id + ".element", d.element == null ? "none" : d.element.id());
            y.set(id + ".level", d.level);
            y.set(id + ".xp", d.xp);
            y.set(id + ".owed-dust", d.owedDust);
        });
        try {
            File tmp = new File(getDataFolder(), "data.tmp");
            y.save(tmp);
            Files.move(tmp.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            getLogger().severe("Could not save player data: " + ex.getMessage());
        }
    }

    static Component text(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    void msg(CommandSender to, String s) { to.sendMessage(text("&8[&dStaff Element&8] &7" + s)); }

    ItemStack item(Material type, String model, String name, String... lore) {
        ItemStack stack = new ItemStack(type);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(text(name));
        meta.lore(Arrays.stream(lore).map(StaffElement::text).toList());
        if (model != null) meta.setItemModel(new NamespacedKey(this, model));
        stack.setItemMeta(meta);
        return stack;
    }

    private ItemStack tag(ItemStack stack, NamespacedKey key, String value) {
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, value);
        stack.setItemMeta(meta);
        return stack;
    }

    String read(ItemStack stack, NamespacedKey key) {
        if (stack == null || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    boolean custom(ItemStack s) { return read(s, idKey) != null || read(s, gemKey) != null; }
    boolean isTrident(ItemStack s) { return read(s, ownerKey) != null; }

    ItemStack dust(int amount) {
        ItemStack s = tag(item(Material.GLOWSTONE_DUST, "mystic_dust", "&dMystic Dust", "&7Used to craft elemental gems"), idKey, "dust");
        s.setAmount(amount);
        return s;
    }

    ItemStack repair(int tier) {
        return tier == 1
                ? tag(item(Material.AMETHYST_SHARD, "repair1", "&bLesser Repair Shard", "&7Right-click: gem level 1 to 2"), idKey, "repair1")
                : tag(item(Material.ECHO_SHARD, "repair2", "&6Greater Repair Shard", "&7Right-click: gem level 2 to 3"), idKey, "repair2");
    }

    ItemStack gem(Element e, int level, int xp) {
        ItemStack s = item(Material.HEART_OF_THE_SEA, "gem_" + e.id() + "_" + level, e.title + " Gem &7(Level " + level + ")",
                "&7XP: " + xp, "&7Right-click to attach to your trident");
        ItemMeta m = s.getItemMeta();
        m.setMaxStackSize(1);
        m.getPersistentDataContainer().set(gemKey, PersistentDataType.STRING, e.id());
        m.getPersistentDataContainer().set(levelKey, PersistentDataType.INTEGER, level);
        m.getPersistentDataContainer().set(xpKey, PersistentDataType.INTEGER, xp);
        s.setItemMeta(m);
        return s;
    }

    ItemStack trident(Player p) {
        Data d = data(p);
        String name = d.element == null ? "&dMystic Trident" : d.element.title + " Mystic Trident &7(Level " + d.level + ")";
        ItemStack s = item(Material.TRIDENT, "trident_" + (d.element == null ? "none" : d.element.id()), name,
                "&7Soulbound to " + p.getName(),
                "&eHOW TO USE",
                "&fRight-click: &7Use ability 1",
                "&fSneak + right-click: &7Use ability 2",
                "&fDouble right-click: &7Use ultimate",
                "&7Abilities depend on your attached gem.",
                "&7Higher gem levels increase damage.",
                "&7Use &f/elements &7for the full ability guide.",
                "&8Made by Nathan");
        ItemMeta m = s.getItemMeta();
        m.setUnbreakable(true);
        m.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, p.getUniqueId().toString());
        s.setItemMeta(m);
        return s;
    }

    /** Keeps exactly one up-to-date trident belonging to this player. */
    void ensureTrident(Player p) {
        if (p.isDead()) return;
        PlayerInventory inv = p.getInventory();
        ItemStack wanted = trident(p);
        String own = p.getUniqueId().toString();
        boolean found = own.equals(read(p.getItemOnCursor(), ownerKey));
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!isTrident(s)) continue;
            if (found || !own.equals(read(s, ownerKey))) {
                inv.setItem(i, null);
            } else {
                found = true;
                if (!s.isSimilar(wanted)) inv.setItem(i, wanted);
            }
        }
        if (!found && !inv.addItem(wanted).isEmpty()) {
            p.sendActionBar(text("&eFree an inventory slot to receive your Mystic Trident"));
        }
    }

    void give(Player p, ItemStack stack) {
        for (ItemStack left : p.getInventory().addItem(stack).values()) {
            Item drop = p.getWorld().dropItem(p.getLocation(), left);
            drop.setOwner(p.getUniqueId());
        }
    }

    void addXp(Player p, int amount) {
        Data d = data(p);
        if (d.element == null || d.level >= 3) return;
        d.xp += amount;
        int need = getConfig().getInt(d.level == 1 ? "xp.level2" : "xp.level3");
        p.sendActionBar(text("&dXP " + Math.min(d.xp, need) + "/" + need));
        if (d.xp >= need) {
            d.level++;
            d.xp = 0;
            save();
            ensureTrident(p);
            msg(p, "Your gem reached &dlevel " + d.level + "&7!");
            p.playSound(p, Sound.ENTITY_PLAYER_LEVELUP, 1, 1);
        }
    }

    private void shaped(String id, ItemStack result, ItemStack[] grid) {
        ShapedRecipe r = new ShapedRecipe(new NamespacedKey(this, id), result);
        String[] shape = new String[3];
        for (int row = 0; row < 3; row++) {
            StringBuilder b = new StringBuilder();
            for (int col = 0; col < 3; col++) {
                int i = row * 3 + col;
                b.append(grid[i] == null ? ' ' : (char) ('a' + i));
            }
            shape[row] = b.toString();
        }
        r.shape(shape);
        for (int i = 0; i < 9; i++) {
            if (grid[i] == null) continue;
            char c = (char) ('a' + i);
            if (custom(grid[i])) r.setIngredient(c, new RecipeChoice.ExactChoice(grid[i]));
            else r.setIngredient(c, grid[i].getType());
        }
        Bukkit.removeRecipe(r.getKey());
        Bukkit.addRecipe(r);
        recipes.put(id, grid);
    }

    private static ItemStack of(Material m) { return new ItemStack(m); }

    private void registerRecipes() {
        // Mystic Dust is deliberately expensive: rare Echo Shard, four Diamonds and four Amethyst Shards.
        shaped("mystic_dust", dust(2), new ItemStack[]{
                of(Material.DIAMOND), of(Material.AMETHYST_SHARD), of(Material.DIAMOND),
                of(Material.AMETHYST_SHARD), of(Material.ECHO_SHARD), of(Material.AMETHYST_SHARD),
                of(Material.DIAMOND), of(Material.AMETHYST_SHARD), of(Material.DIAMOND)});
        for (Element e : Element.values()) {
            ItemStack in = of(e.ingredient);
            shaped("gem_" + e.id(), gem(e, 1, 0), new ItemStack[]{
                    dust(1), in, dust(1), in, of(Material.DIAMOND), in, dust(1), in, dust(1)});
        }
        shaped("repair1", repair(1), new ItemStack[]{
                null, dust(1), null, of(Material.AMETHYST_SHARD), of(Material.IRON_INGOT), of(Material.AMETHYST_SHARD), null, dust(1), null});
        shaped("repair2", repair(2), new ItemStack[]{
                dust(1), of(Material.GOLD_INGOT), dust(1), of(Material.GOLD_INGOT), of(Material.DIAMOND), of(Material.GOLD_INGOT),
                dust(1), of(Material.GOLD_INGOT), dust(1)});
    }

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        if (sub.equals("reload") || sub.equals("give")) {
            if (!s.hasPermission("staffelement.admin")) {
                msg(s, "&cYou don't have permission.");
            } else if (sub.equals("reload")) {
                reloadConfig();
                msg(s, "Config reloaded.");
            } else if (args.length < 3 || Bukkit.getPlayerExact(args[1]) == null) {
                msg(s, "&c/elements give <online player> <fire|water|air|earth|dust|repair1|repair2> [amount]");
            } else {
                int n = 1;
                try {
                    if (args.length > 3) n = Math.clamp(Integer.parseInt(args[3]), 1, 64);
                } catch (NumberFormatException ex) {
                    msg(s, "&cAmount must be a number.");
                    return true;
                }
                Element e = Element.parse(args[2]);
                String id = args[2].toLowerCase();
                if (e == null && !List.of("dust", "repair1", "repair2").contains(id)) {
                    msg(s, "&cUnknown item.");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                for (int i = 0; i < n; i++) {
                    give(target, e != null ? gem(e, 1, 0) : id.equals("dust") ? dust(1) : repair(id.equals("repair1") ? 1 : 2));
                }
                msg(s, "Items given.");
            }
        } else if (sub.equals("help")) {
            msg(s, "/elements, /elements recipes, /elements info" + (s.hasPermission("staffelement.admin") ? ", give, reload" : ""));
        } else if (s instanceof Player p) {
            if (sub.equals("recipes")) menus.recipeList(p);
            else if (sub.equals("info")) {
                Data d = data(p);
                msg(p, d.element == null ? "No gem attached." : d.element.title + " &7level " + d.level + ", XP " + d.xp);
            } else menus.main(p);
        } else {
            msg(s, "Players only.");
        }
        return true;
    }
}
