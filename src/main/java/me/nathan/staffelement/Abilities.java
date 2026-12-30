package me.nathan.staffelement;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

final class Abilities {
    private final StaffElement plugin;
    private final Map<String, Long> cooldowns = new HashMap<>();

    Abilities(StaffElement plugin) { this.plugin = plugin; }

    boolean boosted(Player p, Element e) {
        Location l = p.getLocation();
        World w = l.getWorld();
        Block here = l.getBlock();
        String biome = here.getBiome().getKey().getKey();
        boolean mountain = biome.contains("peaks") || biome.contains("slopes") || biome.contains("windswept");
        int top = w.getHighestBlockYAt(l);
        return switch (e) {
            case FIRE -> w.getEnvironment() == World.Environment.NETHER || nearLava(here);
            case WATER -> p.isInWater() || biome.contains("ocean") || biome.contains("river");
            case AIR -> l.getY() >= 120 || mountain || (w.isThundering() && l.getBlockY() >= top);
            case EARTH -> mountain || (w.getEnvironment() == World.Environment.NORMAL && l.getY() < 60 && l.getY() < top - 5);
        };
    }

    private boolean nearLava(Block b) {
        for (int x = -4; x <= 4; x++)
            for (int y = -2; y <= 2; y++)
                for (int z = -4; z <= 4; z++)
                    if (b.getRelative(x, y, z).getType() == Material.LAVA) return true;
        return false;
    }

    /** One use of an ability. */
    private final class Cast {
        final Player p;
        final double damage, scale;
        final boolean env;
        boolean rewarded;

        Cast(Player p, Element e, int slot, int level) {
            this.p = p;
            scale = plugin.getConfig().getDouble("level-multiplier." + level, 1);
            env = boosted(p, e);
            damage = plugin.getConfig().getDouble("abilities." + e.id() + "." + slot + ".damage") * scale;
        }

        boolean canHit(LivingEntity t) {
            if (t == p || t instanceof ArmorStand || t.isDead() || t.isInvulnerable()) return false;
            if (t instanceof Tameable pet && p.equals(pet.getOwner())) return false;
            if (t instanceof Player o) {
                if (!p.getWorld().getPVP() || o.getGameMode() == GameMode.CREATIVE || o.getGameMode() == GameMode.SPECTATOR) return false;
                var team = p.getScoreboard().getEntryTeam(p.getName());
                return team == null || !team.hasEntry(o.getName());
            }
            return true;
        }

        boolean hit(LivingEntity t, Vector push) {
            if (!canHit(t)) return false;
            double bonus = env ? plugin.getConfig().getDouble(t instanceof Player ? "environment.pvp-bonus" : "environment.mob-bonus", 1) : 1;
            double before = t.getHealth() + t.getAbsorptionAmount();
            t.damage(damage * bonus, p);
            if (!t.isDead() && t.getHealth() + t.getAbsorptionAmount() >= before) return false; // blocked or protected
            if (push != null) t.setVelocity(push);
            if (!rewarded) {
                rewarded = true;
                plugin.addXp(p, plugin.getConfig().getInt("xp.ability-hit"));
            }
            return true;
        }

        List<LivingEntity> near(Location l, double r) {
            return new ArrayList<>(l.getNearbyLivingEntities(r));
        }

        Vector away(Entity t, Location from, double power, double lift) {
            Vector v = t.getLocation().toVector().subtract(from.toVector()).setY(0);
            if (v.lengthSquared() < 0.01) v = new Vector(1, 0, 0);
            return v.normalize().multiply(power).setY(lift);
        }
    }

    void cast(Player p, Element e, int slot, int level) {
        String key = p.getUniqueId() + e.id() + slot;
        long now = System.currentTimeMillis();
        long left = cooldowns.getOrDefault(key, 0L) - now;
        if (left > 0) {
            p.sendActionBar(StaffElement.text("&c" + e.abilities[slot] + " ready in " + (left / 1000 + 1) + "s"));
            return;
        }
        cooldowns.put(key, now + plugin.getConfig().getLong("abilities." + e.id() + "." + slot + ".cooldown") * 1000);
        p.swingMainHand();
        p.sendActionBar(StaffElement.text(e.title + " &f" + e.abilities[slot]));
        Cast c = new Cast(p, e, slot, level);
        World w = p.getWorld();
        Location at = p.getLocation();
        double r = 3 + level;
        switch (e) {
            case FIRE -> {
                if (slot == 0) {
                    sound(p, Sound.ENTITY_BLAZE_SHOOT);
                    projectile(c, Particle.FLAME, null, t -> {
                        if (c.hit(t, null)) t.setFireTicks(40 + level * 20);
                    });
                } else if (slot == 1) {
                    sound(p, Sound.ENTITY_GENERIC_EXPLODE);
                    w.spawnParticle(Particle.EXPLOSION, at.clone().add(0, 1, 0), 8, 2, 0.5, 2);
                    ring(at, r, Particle.FLAME, null);
                    for (LivingEntity t : c.near(at, r)) if (c.hit(t, c.away(t, at, 0.9, 0.4))) t.setFireTicks(60);
                } else {
                    Location target = aim(p, 16);
                    repeat(p, 10, 6, i -> {
                        sound(target, Sound.ITEM_FIRECHARGE_USE);
                        ring(target, r, Particle.FLAME, null);
                        w.spawnParticle(Particle.LAVA, target, 25, r / 2, 1, r / 2);
                        for (LivingEntity t : c.near(target, r)) if (c.hit(t, null)) t.setFireTicks(40);
                    });
                }
            }
            case WATER -> {
                if (slot == 0) {
                    sound(p, Sound.ENTITY_PLAYER_SPLASH);
                    projectile(c, Particle.SPLASH, null, t -> c.hit(t, at.getDirection().multiply(0.7).setY(0.3)));
                } else if (slot == 1) {
                    sound(p, Sound.BLOCK_BEACON_ACTIVATE);
                    ring(at, r, Particle.FALLING_WATER, null);
                    var team = p.getScoreboard().getEntryTeam(p.getName());
                    for (Player ally : at.getNearbyPlayers(r)) {
                        // allies are yourself and your scoreboard team
                        if (ally != p && (team == null || !team.hasEntry(ally.getName()))) continue;
                        var max = ally.getAttribute(Attribute.MAX_HEALTH);
                        if (max != null) ally.setHealth(Math.min(max.getValue(), ally.getHealth() + 4 + level * 2));
                        w.spawnParticle(Particle.HEART, ally.getLocation().add(0, 2, 0), 5, 0.4, 0.2, 0.4);
                    }
                } else {
                    sound(p, Sound.ITEM_TRIDENT_RIPTIDE_3);
                    wave(c, at, Particle.SPLASH, r);
                }
            }
            case AIR -> {
                if (slot == 0) {
                    sound(p, Sound.ENTITY_BREEZE_SHOOT);
                    projectile(c, Particle.CLOUD, null, t -> c.hit(t, at.getDirection().multiply(1.3 * c.scale).setY(0.45)));
                } else if (slot == 1) {
                    sound(p, Sound.ENTITY_ENDER_DRAGON_FLAP);
                    p.setVelocity(at.getDirection().multiply(1.3 + level * 0.25).setY(Math.max(0.35, at.getDirection().getY())));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 40, 0));
                    repeat(p, 2, 8, i -> w.spawnParticle(Particle.CLOUD, p.getLocation(), 12, 0.3, 0.3, 0.3, 0.02));
                } else {
                    Location spot = aim(p, 14);
                    repeat(p, 5, 16, i -> {
                        for (double y = 0; y < 6; y += 0.4) {
                            double a = i * 0.9 + y * 2, radius = 0.5 + y * 0.35;
                            w.spawnParticle(Particle.CLOUD, spot.clone().add(Math.cos(a) * radius, y, Math.sin(a) * radius), 1, 0, 0, 0, 0);
                        }
                        sound(spot, Sound.ENTITY_BREEZE_SHOOT);
                        if (i % 3 == 0) for (LivingEntity t : c.near(spot, r)) c.hit(t, new Vector(0, 0.75, 0));
                    });
                }
            }
            case EARTH -> {
                if (slot == 0) {
                    sound(p, Sound.BLOCK_STONE_BREAK);
                    projectile(c, Particle.BLOCK, Material.STONE.createBlockData(), t -> c.hit(t, at.getDirection().multiply(0.6).setY(0.3)));
                } else if (slot == 1) {
                    sound(p, Sound.ITEM_SHIELD_BLOCK);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60 + level * 20, level >= 3 ? 1 : 0));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 100 + level * 20, level - 1));
                    repeat(p, 5, 12 + level * 4, i -> ring(p.getLocation().add(0, i % 3 * 0.7, 0), 1.2, Particle.BLOCK, Material.STONE.createBlockData()));
                } else {
                    repeat(p, 10, 3, i -> {
                        sound(p, Sound.BLOCK_ANVIL_LAND);
                        ring(at, 2 + i * (r - 2) / 2, Particle.BLOCK, Material.DIRT.createBlockData());
                        for (LivingEntity t : c.near(at, 2 + i * (r - 2) / 2)) c.hit(t, c.away(t, at, 0.7, 0.6));
                    });
                }
            }
        }
    }

    private interface Step { void run(int i); }

    private void repeat(Player p, int period, int times, Step step) {
        World start = p.getWorld();
        new BukkitRunnable() {
            int i;
            @Override public void run() {
                if (i >= times || !p.isOnline() || p.isDead() || p.getWorld() != start) { cancel(); return; }
                step.run(i++);
            }
        }.runTaskTimer(plugin, 0, period);
    }

    private interface Impact { void hit(LivingEntity t); }

    private void projectile(Cast c, Particle particle, Object extra, Impact impact) {
        Location l = c.p.getEyeLocation();
        Vector step = l.getDirection().multiply(0.9);
        new BukkitRunnable() {
            int ticks;
            @Override public void run() {
                l.add(step);
                if (ticks++ > 30 || !c.p.isOnline() || !l.isChunkLoaded() || l.getBlock().getType().isSolid()) { cancel(); return; }
                l.getWorld().spawnParticle(particle, l, 15, 0.2, 0.2, 0.2, 0.01, extra);
                for (LivingEntity t : c.near(l, 1.1)) {
                    if (!c.canHit(t)) continue;
                    impact.hit(t);
                    cancel();
                    return;
                }
            }
        }.runTaskTimer(plugin, 0, 1);
    }

    private void wave(Cast c, Location start, Particle particle, double width) {
        Vector forward = start.getDirection().setY(0).normalize();
        Vector side = new Vector(-forward.getZ(), 0, forward.getX());
        Set<UUID> done = new HashSet<>();
        repeat(c.p, 2, 14, i -> {
            Location front = start.clone().add(forward.clone().multiply(i + 1));
            for (double s = -width / 2; s <= width / 2; s += 0.5) {
                front.getWorld().spawnParticle(particle, front.clone().add(side.clone().multiply(s)).add(0, 0.6, 0), 8, 0.2, 0.5, 0.2);
            }
            sound(front, Sound.ENTITY_PLAYER_SPLASH);
            for (LivingEntity t : c.near(front, width / 2)) {
                if (done.add(t.getUniqueId())) c.hit(t, forward.clone().multiply(1.6).setY(0.5));
            }
        });
    }

    private Location aim(Player p, int range) {
        Block b = p.getTargetBlockExact(range);
        return b != null ? b.getLocation().add(0.5, 1, 0.5) : p.getEyeLocation().add(p.getLocation().getDirection().multiply(range));
    }

    private void ring(Location c, double radius, Particle particle, Object extra) {
        for (int i = 0; i < 36; i++) {
            double a = Math.PI * i / 18;
            c.getWorld().spawnParticle(particle, c.clone().add(Math.cos(a) * radius, 0.2, Math.sin(a) * radius), 2, 0.05, 0.1, 0.05, 0, extra);
        }
    }

    private void sound(Player p, Sound s) { sound(p.getLocation(), s); }
    private void sound(Location l, Sound s) { l.getWorld().playSound(l, s, 1f, 1f); }
}
