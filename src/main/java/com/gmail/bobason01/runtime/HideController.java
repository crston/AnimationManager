package com.gmail.bobason01.runtime;

import com.gmail.bobason01.AnimationManagerPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class HideController {

    static final String NAME_TAG = "am_name";
    private static final int RESYNC_MASK = 15;

    private final Entity entity;
    private final Plugin plugin;
    private final boolean wasInvisible;
    private final boolean wasCollidable;
    private final boolean addedInvis;
    private final Set<UUID> hiddenFrom = new HashSet<>();
    private final Location nameLoc = new Location(null, 0, 0, 0);
    private @Nullable TextDisplay namePlate;
    private int age;

    private HideController(Entity entity, Plugin plugin) {
        this.entity = entity;
        this.plugin = plugin;
        this.wasInvisible = entity instanceof LivingEntity living && living.isInvisible();
        this.wasCollidable = entity instanceof LivingEntity living && living.isCollidable();
        boolean added = false;
        if (entity instanceof LivingEntity living) {
            living.setInvisible(true);
            living.setCollidable(false);
            added = living.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, -1, 0, false, false, false));
        }
        this.addedInvis = added;
        spawnNamePlate();
        hideFromOnline();
    }

    static @Nullable HideController apply(Entity entity, boolean hide) {
        if (!hide) {
            return null;
        }
        Plugin plugin = AnimationManagerPlugin.get();
        if (plugin == null) {
            return null;
        }
        return new HideController(entity, plugin);
    }

    void tick() {
        tickName();
        if ((++age & RESYNC_MASK) != 0) {
            return;
        }
        if (entity instanceof LivingEntity living && living.isValid() && !living.isInvisible()) {
            living.setInvisible(true);
        }
        hideFromOnline();
    }

    void hideFrom(Player viewer) {
        hideFromViewer(viewer);
    }

    void restore() {
        removeNamePlate();
        for (UUID id : hiddenFrom) {
            Player viewer = Bukkit.getPlayer(id);
            if (viewer != null && viewer.isOnline()) {
                viewer.showEntity(plugin, entity);
            }
        }
        hiddenFrom.clear();
        if (!entity.isValid()) {
            return;
        }
        if (entity instanceof LivingEntity living) {
            living.setInvisible(wasInvisible);
            living.setCollidable(wasCollidable);
            if (addedInvis) {
                living.removePotionEffect(PotionEffectType.INVISIBILITY);
            }
        }
    }

    private void spawnNamePlate() {
        Component name = resolveName(entity);
        if (name.equals(Component.empty())) {
            return;
        }
        Location at = nameLocation();
        namePlate = at.getWorld().spawn(at, TextDisplay.class, display -> {
            display.setPersistent(false);
            display.setGravity(false);
            display.setInvulnerable(true);
            display.addScoreboardTag(NAME_TAG);
            display.text(name);
            display.setBillboard(Display.Billboard.CENTER);
            display.setAlignment(TextDisplay.TextAlignment.CENTER);
            display.setSeeThrough(false);
            display.setShadowed(true);
            display.setDefaultBackground(true);
            display.setBackgroundColor(Color.fromARGB(0x40, 0, 0, 0));
            display.setShadowRadius(0f);
            display.setShadowStrength(0f);
            display.setViewRange(64f);
            display.setInterpolationDuration(0);
            display.setTeleportDuration(0);
        });
    }

    private void tickName() {
        TextDisplay plate = namePlate;
        if (plate == null) {
            return;
        }
        if (!entity.isValid() || !plate.isValid()) {
            removeNamePlate();
            return;
        }
        plate.teleport(nameLocation());
    }

    private Location nameLocation() {
        Location at = entity.getLocation(nameLoc);
        at.setY(at.getY() + Math.max(entity.getHeight(), 1.8D) + 0.3D);
        at.setPitch(0f);
        return at;
    }

    private void removeNamePlate() {
        if (namePlate != null) {
            namePlate.remove();
            namePlate = null;
        }
    }

    private void hideFromOnline() {
        for (Player viewer : entity.getWorld().getPlayers()) {
            hideFromViewer(viewer);
        }
    }

    private void hideFromViewer(Player viewer) {
        if (viewer.getUniqueId().equals(entity.getUniqueId()) || !viewer.isOnline()) {
            return;
        }
        if (viewer.canSee(entity)) {
            viewer.hideEntity(plugin, entity);
        }
        hiddenFrom.add(viewer.getUniqueId());
    }

    private static Component resolveName(Entity entity) {
        Component mythic = mythicName(entity);
        if (mythic != null) {
            return mythic;
        }
        Component custom = entity.customName();
        if (custom != null) {
            return custom;
        }
        if (entity instanceof Player player) {
            return player.displayName();
        }
        String raw = entity.getName();
        return raw == null || raw.isBlank() ? Component.empty() : Component.text(raw);
    }

    private static @Nullable Component mythicName(Entity entity) {
        try {
            if (Bukkit.getPluginManager().getPlugin("MythicMobs") == null) {
                return null;
            }
            var mob = io.lumine.mythic.bukkit.MythicBukkit.inst().getMobManager().getActiveMob(entity.getUniqueId());
            if (mob.isEmpty()) {
                return null;
            }
            Object active = mob.get();
            String text = firstString(active, "getDisplayName", "getFancyName");
            if (text == null || text.isBlank()) {
                Object type = active.getClass().getMethod("getType").invoke(active);
                text = firstString(type, "getDisplayName", "getFancyName");
            }
            if (text == null || text.isBlank()) {
                return null;
            }
            return LegacyComponentSerializer.legacyAmpersand().deserialize(text.replace('§', '&'));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static @Nullable String firstString(Object target, String... methods) {
        for (String method : methods) {
            try {
                Object value = target.getClass().getMethod(method).invoke(target);
                if (value instanceof String text && !text.isBlank()) {
                    return text;
                }
                if (value instanceof Component component) {
                    String serialized = LegacyComponentSerializer.legacyAmpersand().serialize(component);
                    if (!serialized.isBlank()) {
                        return serialized;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }
}
