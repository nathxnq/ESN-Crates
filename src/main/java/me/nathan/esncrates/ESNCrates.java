package me.nathan.esncrates;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.meta.SkullMeta;
import java.util.concurrent.ThreadLocalRandom;

public final class ESNCrates extends JavaPlugin implements Listener {

    private NamespacedKey keyTag;
    private File locationFile;
    private YamlConfiguration locations;

    private static final class Menu implements InventoryHolder {
        private Inventory inventory;
        private final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();
        private Consumer<ItemStack> ownItem;
        @Override public Inventory getInventory() { return inventory; }
        void button(int slot, ItemStack icon, Consumer<ClickType> action) {
            inventory.setItem(slot, icon);
            if (action != null) actions.put(slot, action);
        }
    }

    private final Map<UUID, String> pending = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getConfig().setDefaults(new YamlConfiguration());
        keyTag = new NamespacedKey(this, "crate_key");
        locationFile = new File(getDataFolder(), "locations.yml");
        locations = YamlConfiguration.loadConfiguration(locationFile);
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("ESN Systems Crates enabled - Made by Nathan");
    }

    private Component color(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private void msg(CommandSender to, String text) {
        to.sendMessage(color("&8[&bESN Crates&8] &7" + text));
    }

    private ConfigurationSection crate(String id) {
        return getConfig().getConfigurationSection("crates." + id);
    }

    private String position(Block b) {
        return b.getWorld().getName() + "," + b.getX() + "," + b.getY() + "," + b.getZ();
    }

    private String crateAt(Block b) {
        return locations.getString(position(b));
    }

    private String keyId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyTag, PersistentDataType.STRING);
    }

    private ItemStack item(Material material, int amount, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material, amount);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(name);
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    private void give(Player p, ItemStack stack) {
        p.getInventory().addItem(stack).values()
                .forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
    }

    private ItemStack makeKey(String id, int amount) {
        ItemStack key = item(Material.TRIPWIRE_HOOK, amount,
                color(crate(id).getString("name", id) + " Key"),
                List.of(color("&7Right-click the crate to open it"), color("&8Made by Nathan")));
        ItemMeta meta = key.getItemMeta();
        meta.getPersistentDataContainer().set(keyTag, PersistentDataType.STRING, id);
        meta.setEnchantmentGlintOverride(true);
        key.setItemMeta(meta);
        return key;
    }

    private List<ConfigurationSection> rewards(String id) {
        List<ConfigurationSection> list = new ArrayList<>();
        ConfigurationSection section = crate(id).getConfigurationSection("rewards");
        if (section == null) return list;
        for (String name : section.getKeys(false)) {
            ConfigurationSection r = section.getConfigurationSection(name);
            if (r != null && r.getInt("weight") > 0) list.add(r);
        }
        return list;
    }

    private Material material(ConfigurationSection r) {
        Material m = Material.matchMaterial(r.getString("material", "PAPER"));
        return m == null || !m.isItem() || m.isAir() ? Material.PAPER : m;
    }

    private Menu menu(int size, String title) {
        Menu m = new Menu();
        m.inventory = Bukkit.createInventory(m, size, color(title));
        return m;
    }

    private ItemStack icon(Material type, String name, String... lines) {
        List<Component> lore = new ArrayList<>();
        for (String line : lines) lore.add(color(line));
        return item(type, 1, color(name), lore);
    }

    private ItemStack prize(ConfigurationSection r) {
        ItemStack saved = r.getItemStack("item");
        return saved != null ? saved.clone() : new ItemStack(material(r), Math.max(1, r.getInt("amount", 1)));
    }

    private String rewardName(ConfigurationSection r) {
        String name = r.getString("name");
        if (name != null) return name;
        ItemStack i = prize(r);
        return i.getAmount() + "x " + i.getType().name().toLowerCase().replace('_', ' ');
    }

    private ItemStack rewardIcon(ConfigurationSection r, int total, String... extra) {
        ItemStack i = prize(r);
        ItemMeta meta = i.getItemMeta();
        List<Component> lore = new ArrayList<>();
        lore.add(color("&7Chance: &e" + String.format("%.1f%%", r.getInt("weight") * 100.0 / total)));
        for (String line : extra) lore.add(color(line));
        meta.lore(lore);
        i.setItemMeta(meta);
        return i;
    }

    private int total(List<ConfigurationSection> list) {
        return list.stream().mapToInt(r -> r.getInt("weight")).sum();
    }

    private void preview(Player p, String id) {
        List<ConfigurationSection> list = rewards(id);
        Menu m = menu(54, title(id) + " &8| By Nathan");
        for (int i = 0; i < Math.min(45, list.size()); i++) {
            m.button(i, rewardIcon(list.get(i), total(list)), null);
        }
        p.openInventory(m.inventory);
    }

    private String title(String id) {
        return crate(id).getString("name", id);
    }

    private List<String> ids() {
        ConfigurationSection s = getConfig().getConfigurationSection("crates");
        return s == null ? List.of() : new ArrayList<>(s.getKeys(false));
    }

    private void adminMenu(Player p) {
        Menu m = menu(54, "&8ESN Crates Admin | By Nathan");
        List<String> ids = ids();
        for (int i = 0; i < Math.min(45, ids.size()); i++) {
            String id = ids.get(i);
            m.button(i, icon(Material.CHEST, title(id), "&7ID: " + id, "&eClick to edit"), c -> crateMenu(p, id));
        }
        m.button(49, icon(Material.LIME_DYE, "&aCreate new crate"), c -> {
            int n = 1;
            while (crate("crate" + n) != null) n++;
            String id = "crate" + n;
            getConfig().set("crates." + id + ".name", "&eCrate " + n);
            saveConfig();
            crateMenu(p, id);
        });
        p.openInventory(m.inventory);
    }

    private void crateMenu(Player p, String id) {
        if (crate(id) == null) { adminMenu(p); return; }
        Menu m = menu(54, title(id) + " &8| Edit");
        List<ConfigurationSection> list = rewards(id);
        for (int i = 0; i < Math.min(36, list.size()); i++) {
            ConfigurationSection r = list.get(i);
            m.button(i, rewardIcon(r, total(list), "&aLeft: more likely", "&cRight: less likely", "&4Shift: delete"), c -> {
                if (c.isShiftClick()) getConfig().set(r.getCurrentPath(), null);
                else r.set("weight", Math.max(1, r.getInt("weight") + (c.isRightClick() ? -1 : 1)));
                saveConfig();
                crateMenu(p, id);
            });
        }
        m.ownItem = stack -> {
            if (rewards(id).size() >= 36) { msg(p, "&cThis crate is full."); return; }
            String path = "crates." + id + ".rewards.r" + System.currentTimeMillis();
            getConfig().set(path + ".item", stack.clone());
            getConfig().set(path + ".weight", 10);
            saveConfig();
            crateMenu(p, id);
        };
        m.button(40, icon(Material.PAPER, "&fAdd rewards", "&7Click an item in your own inventory"), null);
        m.button(45, icon(Material.CHEST, "&aSet crate block"), c -> choose(p, id, "&eNow click the block to use as this crate."));
        m.button(46, icon(Material.BARRIER, "&cRemove crate block"), c -> choose(p, "", "&eNow click the crate block to remove."));
        m.button(47, icon(Material.TRIPWIRE_HOOK, "&bGive keys"), c -> giveMenu(p, id));
        int price = crate(id).getInt("price");
        int step = economy() == null ? 1 : 100;
        m.button(49, icon(Material.EMERALD, "&aKey price: " + (price == 0 ? "not for sale" : price + " " + currency()),
                "&7Left +" + step + ", right -" + step, "&7Shift for x10"), c -> {
            int change = step * (c.isShiftClick() ? 10 : 1) * (c.isRightClick() ? -1 : 1);
            crate(id).set("price", Math.max(0, price + change));
            saveConfig();
            crateMenu(p, id);
        });
        m.button(52, icon(Material.TNT, "&4Delete crate", "&7Shift-click to confirm"), c -> {
            if (!c.isShiftClick()) return;
            getConfig().set("crates." + id, null);
            saveConfig();
            for (String key : locations.getKeys(false)) {
                if (id.equals(locations.getString(key))) locations.set(key, null);
            }
            saveLocations();
            adminMenu(p);
        });
        m.button(53, icon(Material.ARROW, "&7Back"), c -> adminMenu(p));
        p.openInventory(m.inventory);
    }

    private void choose(Player p, String id, String text) {
        pending.put(p.getUniqueId(), id);
        p.closeInventory();
        msg(p, text);
    }

    private void giveMenu(Player p, String id) {
        Menu m = menu(54, "&8Give keys");
        int slot = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (slot == 45) break;
            ItemStack head = icon(Material.PLAYER_HEAD, "&f" + target.getName(), "&7Left: 1  Right: 5  Shift: 16");
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(target);
            head.setItemMeta(meta);
            m.button(slot++, head, c -> {
                if (!target.isOnline()) return;
                int amount = c.isShiftClick() ? 16 : c.isRightClick() ? 5 : 1;
                give(target, makeKey(id, amount));
                msg(p, "Gave " + amount + " key(s) to " + target.getName());
            });
        }
        m.button(49, icon(Material.NETHER_STAR, "&eGive everyone 1 key"), c ->
                Bukkit.getOnlinePlayers().forEach(t -> give(t, makeKey(id, 1))));
        m.button(53, icon(Material.ARROW, "&7Back"), c -> crateMenu(p, id));
        p.openInventory(m.inventory);
    }

    private void shop(Player p) {
        Menu m = menu(54, "&8ESN Key Shop | By Nathan");
        int slot = 0;
        for (String id : ids()) {
            int price = crate(id).getInt("price");
            if (price <= 0 || slot == 54) continue;
            m.button(slot++, icon(Material.TRIPWIRE_HOOK, title(id) + " Key",
                    "&7Price: &a" + price + " " + currency(), "&7Left: buy 1  Right: buy 5"),
                    c -> buy(p, id, c.isRightClick() ? 5 : 1));
        }
        p.openInventory(m.inventory);
    }

    // Uses Vault money if an economy plugin is installed, otherwise emeralds
    private Object[] economy() {
        for (Class<?> service : getServer().getServicesManager().getKnownServices()) {
            if (!service.getName().equals("net.milkbowl.vault.economy.Economy")) continue;
            var provider = getServer().getServicesManager().getRegistration(service);
            if (provider != null) return new Object[]{service, provider.getProvider()};
        }
        return null;
    }

    private String currency() {
        return economy() == null ? "emeralds" : "money";
    }

    private void buy(Player p, String id, int amount) {
        if (crate(id) == null || crate(id).getInt("price") <= 0) return;
        int cost = crate(id).getInt("price") * amount;
        Object[] eco = economy();
        boolean paid = false;
        if (eco == null) {
            if (p.getInventory().containsAtLeast(new ItemStack(Material.EMERALD), cost)) {
                paid = p.getInventory().removeItem(new ItemStack(Material.EMERALD, cost)).isEmpty();
            }
        } else {
            try {
                Object response = ((Class<?>) eco[0]).getMethod("withdrawPlayer", OfflinePlayer.class, double.class)
                        .invoke(eco[1], p, (double) cost);
                paid = (boolean) response.getClass().getMethod("transactionSuccess").invoke(response);
            } catch (ReflectiveOperationException ex) {
                getLogger().severe("Vault payment failed: " + ex);
            }
        }
        if (!paid) { msg(p, "&cYou can't afford that (" + cost + " " + currency() + ")."); return; }
        give(p, makeKey(id, amount));
        msg(p, "Bought " + amount + " key(s).");
    }

    private void open(Player p, String id, ItemStack key) {
        List<ConfigurationSection> list = rewards(id);
        if (list.isEmpty()) {
            msg(p, "&cThis crate has no rewards. Your key was not used.");
            return;
        }
        int roll = ThreadLocalRandom.current().nextInt(list.stream().mapToInt(r -> r.getInt("weight")).sum());
        ConfigurationSection won = list.getLast();
        for (ConfigurationSection r : list) {
            roll -= r.getInt("weight");
            if (roll < 0) { won = r; break; }
        }
        key.setAmount(key.getAmount() - 1);
        String command = won.getString("command");
        if (command != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", p.getName()));
        } else {
            give(p, prize(won));
        }
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        msg(p, "You won &e" + rewardName(won) + "&7!");
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Block block = e.getClickedBlock();
        if (block == null || e.getHand() != EquipmentSlot.HAND) return;
        String chosen = pending.remove(e.getPlayer().getUniqueId());
        if (chosen != null && e.getPlayer().hasPermission("esncrates.admin")) {
            e.setCancelled(true);
            locations.set(position(block), chosen.isEmpty() ? null : chosen);
            saveLocations();
            msg(e.getPlayer(), chosen.isEmpty() ? "Crate removed." : "Crate set!");
            return;
        }
        String id = crateAt(block);
        if (id == null || crate(id) == null) return;
        Player p = e.getPlayer();
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            e.setCancelled(true);
            preview(p, id);
        } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            e.setCancelled(true);
            ItemStack held = p.getInventory().getItemInMainHand();
            if (id.equals(keyId(held))) open(p, id, held);
            else msg(p, "&cYou need a key for this crate. Left-click to see the rewards.");
        }
    }

    // Keys can't be placed or crafted with
    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (keyId(e.getItemInHand()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack i : e.getInventory().getMatrix()) {
            if (keyId(i) != null) e.getInventory().setResult(null);
        }
    }

    // Crates can't be broken or blown up
    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (crateAt(e.getBlock()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> crateAt(b) != null);
    }

    @EventHandler
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> crateAt(b) != null);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        ClickType click = e.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT
                && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) return;
        Consumer<ClickType> action = m.actions.get(e.getRawSlot());
        ItemStack clicked = e.getCurrentItem();
        Runnable run = null;
        if (action != null) run = () -> action.accept(click);
        else if (m.ownItem != null && e.getClickedInventory() == e.getView().getBottomInventory()
                && clicked != null && !clicked.getType().isAir() && keyId(clicked) == null) {
            ItemStack copy = clicked.clone();
            run = () -> m.ownItem.accept(copy);
        }
        // run next tick, and only if the same menu is still open
        Runnable task = run;
        if (task != null) Bukkit.getScheduler().runTask(this, () -> {
            if (e.getWhoClicked().getOpenInventory().getTopInventory().getHolder() == m) task.run();
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    private void saveLocations() {
        try {
            locations.save(locationFile);
        } catch (IOException ex) {
            getLogger().severe("Could not save crate locations: " + ex.getMessage());
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String first = args.length == 0 ? "" : args[0].toLowerCase();
        if (sender instanceof Player p) {
            if (first.equals("shop") || (first.isEmpty() && !p.hasPermission("esncrates.admin"))) {
                shop(p);
                return true;
            }
            if (first.isEmpty() && p.hasPermission("esncrates.admin")) {
                adminMenu(p);
                return true;
            }
        }
        if (!sender.hasPermission("esncrates.admin")) {
            msg(sender, "&cNo permission.");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        ConfigurationSection crates = getConfig().getConfigurationSection("crates");
        if (sub.equals("reload")) {
            reloadConfig();
            getConfig().setDefaults(new YamlConfiguration());
            msg(sender, "Config reloaded.");
        } else if (sub.equals("rename") && args.length >= 3 && crate(args[1].toLowerCase()) != null) {
            crate(args[1].toLowerCase()).set("name", String.join(" ", List.of(args).subList(2, args.length)));
            saveConfig();
            msg(sender, "Renamed.");
        } else if (sub.equals("list")) {
            msg(sender, "Crates: " + (crates == null ? "none" : String.join(", ", crates.getKeys(false))));
        } else if (sub.equals("give") && args.length >= 3) {
            Player target = Bukkit.getPlayerExact(args[1]);
            String id = args[2].toLowerCase();
            int amount = 1;
            try {
                if (args.length > 3) amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException ex) {
                amount = 0;
            }
            if (target == null || crate(id) == null || amount < 1 || amount > 64) {
                msg(sender, "&cCheck the player is online, the crate exists and the amount is 1-64.");
            } else {
                give(target, makeKey(id, amount));
                msg(sender, "Gave " + amount + " " + id + " key(s) to " + target.getName() + ".");
            }
        } else if ((sub.equals("set") || sub.equals("remove")) && sender instanceof Player p) {
            Block b = p.getTargetBlockExact(5);
            if (b == null) {
                msg(p, "&cLook at a block first.");
            } else if (sub.equals("remove")) {
                locations.set(position(b), null);
                saveLocations();
                msg(p, "Crate removed.");
            } else if (args.length < 2 || crate(args[1].toLowerCase()) == null) {
                msg(p, "&cUsage: /crate set <crate>");
            } else {
                locations.set(position(b), args[1].toLowerCase());
                saveLocations();
                msg(p, "Crate set.");
            }
        } else {
            msg(sender, "/crate give <player> <crate> [amount], set <crate>, remove, list, reload, rename <crate> <name>, shop");
        }
        return true;
    }
}
