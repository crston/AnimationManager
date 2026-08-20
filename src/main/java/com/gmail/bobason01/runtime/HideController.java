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
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.Nullable;

/**
 * Hides the live skin with invisibility and hides worn armor/held gear from
 * other viewers purely via equipment packets while PixelSkin plays. The real
 * equipment on the entity is never touched, so gear-bound attribute modifiers
 * (e.g. MMOItems max-health stats) are never recalculated and health can't
 * drop from this. The client-facing render is restored when the animation stops.
 */
final class HideController {

    static final String NAME_TAG = "am_name";
    private static final int RESYNC_MASK = 15;
    private static final EquipmentSlot[] GEAR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.HAND, EquipmentSlot.OFF_HAND
    };

    private final Entity entity;
    private final boolean wasInvisible;
    private final boolean wasCollidable;
    private final boolean addedInvis;
    private final Location nameLoc = new Location(null, 0, 0, 0);
    private final ItemStack[] savedGear = new ItemStack[GEAR_SLOTS.length];
    private final boolean hasGear;
    private @Nullable TextDisplay namePlate;
    private final CosmeticHider cosmetics;
    private int age;

    private HideController(Entity entity, Plugin plugin) {
        this.entity = entity;
        this.wasInvisible = entity instanceof LivingEntity living && living.isInvisible();
        this.wasCollidable = entity instanceof LivingEntity living && living.isCollidable();
        boolean added = false;
        if (entity instanceof LivingEntity living) {
            living.setInvisible(true);
            living.setCollidable(false);
            added = living.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, -1, 0, false, false, false));
        }
        this.addedInvis = added;
        mergeHmc();
        this.hasGear = snapshotGear();
        hideEquipmentPackets();
        this.cosmetics = new CosmeticHider(plugin, entity);
        if (!(entity instanceof Player)) {
            spawnNamePlate();
        }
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
        cosmetics.tick();
        hideEquipmentPackets();
        if ((++age & RESYNC_MASK) != 0) {
            return;
        }
        if (entity instanceof LivingEntity living && living.isValid() && !living.isInvisible()) {
            living.setInvisible(true);
        }
    }

    ItemStack[] gearSnapshot() {
        ItemStack[] copy = new ItemStack[savedGear.length];
        for (int i = 0; i < savedGear.length; i++) {
            copy[i] = savedGear[i];
        }
        return copy;
    }

    void restore() {
        removeNamePlate();
        if (!entity.isValid()) {
            cosmetics.restore();
            return;
        }
        if (entity instanceof LivingEntity living) {
            living.setInvisible(wasInvisible);
            living.setCollidable(wasCollidable);
            if (addedInvis) {
                living.removePotionEffect(PotionEffectType.INVISIBILITY);
            }
        }
        if (hasGear) {
            showEquipmentPackets();
        }
        cosmetics.restore();
    }

    private void mergeHmc() {
        var cosmetics = HmcGear.items(entity.getUniqueId());
        if (cosmetics.isEmpty() || !(entity instanceof LivingEntity living)) {
            return;
        }
        EntityEquipment equipment = living.getEquipment();
        for (var e : cosmetics.entrySet()) {
            int i = indexOf(e.getKey());
            if (i < 0) {
                continue;
            }
            if (savedGear[i] == null) {
                savedGear[i] = e.getValue();
            }
        }
        if (equipment == null) {
            return;
        }
    }

    private static int indexOf(EquipmentSlot slot) {
        for (int i = 0; i < GEAR_SLOTS.length; i++) {
            if (GEAR_SLOTS[i] == slot) {
                return i;
            }
        }
        return -1;
    }

    private void hideEquipmentPackets() {
        if (!(entity instanceof LivingEntity living) || !living.isValid()) {
            return;
        }
        for (Player viewer : entity.getWorld().getPlayers()) {
            try {
                for (EquipmentSlot slot : GEAR_SLOTS) {
                    viewer.sendEquipmentChange(living, slot, ItemStack.empty());
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void showEquipmentPackets() {
        if (!(entity instanceof LivingEntity living) || !living.isValid()) {
            return;
        }
        for (Player viewer : entity.getWorld().getPlayers()) {
            try {
                for (int i = 0; i < GEAR_SLOTS.length; i++) {
                    viewer.sendEquipmentChange(living, GEAR_SLOTS[i], savedGear[i] == null ? ItemStack.empty() : savedGear[i]);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private boolean snapshotGear() {
        if (!(entity instanceof LivingEntity living)) {
            return false;
        }
        EntityEquipment equipment = living.getEquipment();
        if (equipment == null) {
            return false;
        }
        // Read-only: the real armor/weapon stays equipped the whole time so any
        // attribute modifiers baked into the gear (e.g. MMOItems max-health stats)
        // are never recalculated. Only the client-facing render is hidden, via
        // hideEquipmentPackets()/showEquipmentPackets() below.
        for (int i = 0; i < GEAR_SLOTS.length; i++) {
            ItemStack item = equipment.getItem(GEAR_SLOTS[i]);
            if (item != null && !item.getType().isAir()) {
                savedGear[i] = item.clone();
            }
        }
        return true;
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

    private static Component resolveName(Entity entity) {
        Component mythic = mythicName(entity);
        if (mythic != null) {
            return mythic;
        }
        Component custom = entity.customName();
        if (custom != null) {
            return custom;
        }
        return Component.empty();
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
