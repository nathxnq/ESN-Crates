package me.nathan.staffelement;

import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

final class Listeners implements Listener {
    private final StaffElement plugin;
    private final Abilities abilities;
    private final Map<UUID, BukkitTask> pending = new HashMap<>();
    private final Map<UUID, Integer> lastClick = new HashMap<>();
    private final Map<String, Long> pvpRewards = new HashMap<>();

    Listeners(StaffElement plugin, Abilities abilities) {
        this.plugin = plugin;
        this.abilities = abilities;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.ensureTrident(p);
        plugin.recipes.keySet().forEach(k -> p.discoverRecipe(new NamespacedKey(plugin, k)));
        payDust(p);
        String url = plugin.getConfig().getString("resource-pack.url", "");
        String sha = plugin.getConfig().getString("resource-pack.sha1", "");
        if (url.isBlank() || !sha.matches("[0-9a-fA-F]{40}")) {
            plugin.getLogger().warning("Set resource-pack.url and sha1 in config.yml to send the resource pack.");
        } else {
            p.setResourcePack(url, HexFormat.of().parseHex(sha), StaffElement.text("&dStaff Element textures"),
                    plugin.getConfig().getBoolean("resource-pack.required"));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        BukkitTask t = pending.remove(e.getPlayer().getUniqueId());
        if (t != null) t.cancel();
        plugin.save();
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            plugin.ensureTrident(e.getPlayer());
            payDust(e.getPlayer());
        });
    }

    private void payDust(Player p) {
        StaffElement.Data d = plugin.data(p);
        if (p.isDead() || d.owedDust <= 0) return;
        plugin.give(p, plugin.dust(d.owedDust));
        d.owedDust = 0;
        plugin.save();
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = e.getItem();
        if (item == null || (!plugin.custom(item) && !plugin.isTrident(item))) return;
        boolean container = e.getClickedBlock() != null && e.getClickedBlock().getType().isInteractable() && !e.getPlayer().isSneaking();
        e.setUseItemInHand(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND || container) return;
        Player p = e.getPlayer();
        if (plugin.isTrident(item)) click(p);
        else if (plugin.read(item, plugin.gemKey) != null) attach(p, item);
        else repair(p, item);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityClick(PlayerInteractEntityEvent e) {
        ItemStack held = e.getPlayer().getInventory().getItem(e.getHand());
        if (!plugin.isTrident(held) && !plugin.custom(held)) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND && plugin.isTrident(held)) click(e.getPlayer());
    }

    private void click(Player p) {
        UUID id = p.getUniqueId();
        int now = Bukkit.getCurrentTick();
        if (now - lastClick.getOrDefault(id, -10) < 2) return;
        lastClick.put(id, now);
        if (plugin.data(p).element == null) {
            p.sendActionBar(StaffElement.text("&7Attach an elemental gem first. See /elements"));
            return;
        }
        BukkitTask first = pending.remove(id);
        if (first != null) {
            first.cancel();
            use(p, 2);
            return;
        }
        int slot = p.isSneaking() ? 1 : 0;
        pending.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pending.remove(id);
            use(p, slot);
        }, plugin.getConfig().getLong("double-click-ticks")));
    }

    private void use(Player p, int slot) {
        StaffElement.Data d = plugin.data(p);
        if (!p.isOnline() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR || d.element == null
                || !plugin.isTrident(p.getInventory().getItemInMainHand())) return;
        abilities.cast(p, d.element, slot, d.level);
    }

    private void repair(Player p, ItemStack shard) {
        String id = plugin.read(shard, plugin.idKey);
        if (id == null || !id.startsWith("repair")) return;
        int from = id.equals("repair1") ? 1 : 2;
        StaffElement.Data d = plugin.data(p);
        if (d.element == null || d.level != from || plugin.animating.contains(p.getUniqueId())) {
            plugin.msg(p, "This shard only repairs an attached level " + from + " gem.");
            return;
        }
        shard.setAmount(shard.getAmount() - 1);
        d.level++;
        plugin.save();
        plugin.ensureTrident(p);
        p.playSound(p, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1, 1);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1, 0), 30, 0.5, 0.8, 0.5);
        plugin.msg(p, "Gem repaired to level " + d.level + ".");
    }

    private void attach(Player p, ItemStack gem) {
        if (plugin.animating.contains(p.getUniqueId())) return;
        plugin.ensureTrident(p);
        if (!Arrays.stream(p.getInventory().getContents()).anyMatch(plugin::isTrident)) {
            plugin.msg(p, "You need your Mystic Trident in your inventory.");
            return;
        }
        Element element = Element.parse(plugin.read(gem, plugin.gemKey));
        var pdc = gem.getItemMeta().getPersistentDataContainer();
        int level = Math.clamp(pdc.getOrDefault(plugin.levelKey, PersistentDataType.INTEGER, 1), 1, 3);
        int xp = pdc.getOrDefault(plugin.xpKey, PersistentDataType.INTEGER, 0);
        StaffElement.Data d = plugin.data(p);
        ItemStack old = d.element == null ? null : plugin.gem(d.element, d.level, d.xp);
        // commit first so quitting or dying mid-animation cannot duplicate or lose the gem
        gem.setAmount(gem.getAmount() - 1);
        d.element = element;
        d.level = level;
        d.xp = xp;
        if (old != null) plugin.give(p, old);
        plugin.save();
        animate(p, element, level);
    }

    private void animate(Player p, Element element, int level) {
        UUID id = p.getUniqueId();
        plugin.animating.add(id);
        Location l = p.getEyeLocation().add(p.getLocation().getDirection().multiply(2));
        ItemStack before = plugin.item(Material.TRIDENT, "trident_none", "Trident");
        ItemDisplay trident = l.getWorld().spawn(l, ItemDisplay.class, x -> {
            x.setItemStack(before);
            x.setPersistent(false);
        });
        ItemDisplay gem = l.getWorld().spawn(l.clone().add(1.2, 0, 0), ItemDisplay.class, x -> {
            x.setItemStack(plugin.gem(element, level, 0));
            x.setPersistent(false);
        });
        plugin.displays.add(trident);
        plugin.displays.add(gem);
        Particle particle = switch (element) {
            case FIRE -> Particle.FLAME;
            case WATER -> Particle.SPLASH;
            case AIR -> Particle.CLOUD;
            case EARTH -> Particle.HAPPY_VILLAGER;
        };
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                if (t >= 60 || !p.isOnline() || p.isDead()) {
                    trident.remove();
                    gem.remove();
                    plugin.displays.remove(trident);
                    plugin.displays.remove(gem);
                    plugin.animating.remove(id);
                    if (p.isOnline()) plugin.ensureTrident(p);
                    cancel();
                    return;
                }
                trident.setRotation(t * 18f, 0);
                double a = t * 0.3, radius = Math.max(0, 1.2 - t * 0.03);
                l.getWorld().spawnParticle(particle, l.clone().add(Math.cos(a), 0, Math.sin(a)), 4, 0.05, 0.2, 0.05, 0);
                if (gem.isValid()) gem.teleport(l.clone().add(Math.cos(a) * radius, 0, Math.sin(a) * radius));
                if (t == 40) {
                    gem.remove();
                    trident.setItemStack(plugin.trident(p));
                    p.playSound(p, Sound.BLOCK_BEACON_ACTIVATE, 1, 1.4f);
                }
                t++;
            }
        }.runTaskTimer(plugin, 0, 1);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        e.getDrops().removeIf(plugin::isTrident);
        BukkitTask t = pending.remove(p.getUniqueId());
        if (t != null) t.cancel();
        StaffElement.Data d = plugin.data(p);
        Player killer = p.getKiller() == p ? null : p.getKiller();
        if (killer != null && reward(killer, p)) plugin.addXp(killer, plugin.getConfig().getInt("xp.player-kill"));
        if (d.element == null) return;
        d.level--;
        if (d.level <= 0) {
            d.element = null;
            d.level = 0;
            d.xp = 0;
            plugin.msg(p, "&cYour gem shattered.");
        } else {
            plugin.msg(p, "&cYour gem cracked. It is now level " + d.level + ".");
        }
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 1, 0.7f);
        int amount = plugin.getConfig().getInt("death-dust");
        if (killer != null) {
            if (reward(killer, p)) {
                drop(p.getLocation(), amount, killer.getUniqueId());
                pvpRewards.put(killer.getUniqueId() + ":" + p.getUniqueId(), System.currentTimeMillis());
            }
        } else {
            var cause = p.getLastDamageCause() == null ? null : p.getLastDamageCause().getCause();
            if (cause == EntityDamageEvent.DamageCause.VOID || cause == EntityDamageEvent.DamageCause.LAVA
                    || cause == EntityDamageEvent.DamageCause.FIRE || cause == EntityDamageEvent.DamageCause.FIRE_TICK) {
                d.owedDust += amount;
            } else {
                drop(p.getLocation(), amount, p.getUniqueId());
            }
        }
        plugin.save();
    }

    private boolean reward(Player killer, Player victim) {
        long last = pvpRewards.getOrDefault(killer.getUniqueId() + ":" + victim.getUniqueId(), 0L);
        return System.currentTimeMillis() - last > plugin.getConfig().getLong("pvp-reward-cooldown") * 1000;
    }

    private void drop(Location l, int amount, UUID owner) {
        if (amount <= 0) return;
        Item item = l.getWorld().dropItem(l, plugin.dust(amount));
        item.setOwner(owner);
        item.setInvulnerable(true);
        item.setUnlimitedLifetime(true);
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || e.getEntity() instanceof Player) return;
        plugin.addXp(killer, plugin.getConfig().getInt("xp.mob-kill"));
        if (e.getEntity() instanceof Monster && Math.random() < plugin.getConfig().getDouble("mob-dust-chance")) {
            e.getDrops().add(plugin.dust(1));
        }
    }

    // ---- soulbound protection ----
    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (plugin.isTrident(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        String owner = plugin.read(e.getItem().getItemStack(), plugin.ownerKey);
        if (owner != null && !owner.equals(e.getEntity().getUniqueId().toString())) e.setCancelled(true);
    }

    @EventHandler
    public void onStand(PlayerArmorStandManipulateEvent e) {
        if (plugin.isTrident(e.getPlayerItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onFrame(PlayerItemFrameChangeEvent e) {
        if (plugin.isTrident(e.getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onThrow(ProjectileLaunchEvent e) {
        if (e.getEntity() instanceof Trident t && plugin.isTrident(t.getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        List<ItemStack> involved = new ArrayList<>();
        involved.add(e.getCurrentItem());
        involved.add(e.getCursor());
        if (e.getHotbarButton() >= 0) involved.add(e.getWhoClicked().getInventory().getItem(e.getHotbarButton()));
        if (e.getClick() == ClickType.SWAP_OFFHAND) involved.add(e.getWhoClicked().getInventory().getItemInOffHand());
        InventoryType top = e.getView().getTopInventory().getType();
        boolean trident = involved.stream().anyMatch(plugin::isTrident);
        boolean bundle = involved.stream().anyMatch(i -> i != null && i.getType().name().endsWith("BUNDLE"));
        boolean brewing = top == InventoryType.BREWING && involved.stream().anyMatch(plugin::custom);
        if (brewing || (trident && (bundle || top != InventoryType.CRAFTING))) e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (plugin.isTrident(e.getOldCursor()) && e.getView().getTopInventory().getType() != InventoryType.CRAFTING) e.setCancelled(true);
    }

    @EventHandler
    public void onHopper(InventoryMoveItemEvent e) {
        if (e.getDestination().getType() == InventoryType.BREWING && plugin.custom(e.getItem())) e.setCancelled(true);
    }

    // custom items must not work as vanilla ingredients
    private boolean wrongRecipe(Object recipe, ItemStack[] matrix) {
        if (Arrays.stream(matrix).noneMatch(i -> plugin.custom(i) || plugin.isTrident(i))) return false;
        return !(recipe instanceof Keyed k && k.getKey().getNamespace().equals(plugin.ownerKey.getNamespace()));
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        if (wrongRecipe(e.getRecipe(), e.getInventory().getMatrix())) e.getInventory().setResult(null);
    }

    @EventHandler
    public void onCrafter(CrafterCraftEvent e) {
        if (e.getBlock().getState() instanceof org.bukkit.block.Crafter c && wrongRecipe(e.getRecipe(), c.getInventory().getContents())) {
            e.setCancelled(true);
        }
    }
}
