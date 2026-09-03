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

import java.lang.reflect.Method;

/**
 * Hides the live skin with invisibility and hides worn armor/held gear while
 * PixelSkin plays. Armor is actually removed from the real equipment slots (not
 * just faked via equipment packets) - packet-only hiding looked right to OTHER
 * viewers but not to the wearer's own client: a player's own third-person (F5)
 * render sources its equipped items from its own tracked inventory state rather
 * than from equipment-sync packets aimed at its own entity ID, so a fake "empty"
 * packet sent to the wearer about themselves is simply not applied - the wearer
 * kept seeing their own "hidden" armor even though everyone else saw it hidden
 * correctly. Actually clearing the slot fixes that for every viewer uniformly.
 * <p>
 * The real risk with actually removing gear is health: some plugins (e.g.
 * MMOItems) attach max-health attribute modifiers to armor, so removing it can
 * clamp current health down, and Bukkit does not restore that clamped amount on
 * its own once the attribute comes back. We explicitly snapshot health before
 * clearing and restore it after re-equipping (see restore()), so health can't
 * end up permanently lower than it was before the animation started.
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
    // Parallel to savedGear: true where that slot's item actually came off the
    // real entity's own Bukkit equipment, false where it came off a LibsDisguises
    // watcher overlay instead - see snapshotGear()/disguiseEquipmentItem(). Only
    // real-sourced slots may ever be cleared/restored on the real entity; a
    // disguise-sourced item must never be written onto the real entity's
    // equipment (it was never really equipped there).
    private final boolean[] savedFromReal = new boolean[GEAR_SLOTS.length];
    private final boolean hasGear;
    private double savedHealth = -1;
    private @Nullable TextDisplay namePlate;
    private final CosmeticHider cosmetics;
    private int age;
    private @Nullable Object disguiseWatcher;
    private boolean disguiseWasInvisible;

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
        // Resolve the disguise watcher BEFORE snapshotting gear: a LibsDisguises
        // PlayerDisguise renders its own worn armor/weapon from the watcher's own
        // equipment overlay, independent of the real entity's Bukkit equipment -
        // snapshotGear() below needs disguiseWatcher already set so it can find
        // gear that only exists on the disguise, not the real entity.
        applyDisguiseHide(plugin);
        this.hasGear = snapshotGear();
        if (this.hasGear && entity instanceof LivingEntity living) {
            savedHealth = living.getHealth();
        }
        clearRealGear();
        this.cosmetics = new CosmeticHider(plugin, entity);
        if (!(entity instanceof Player)) {
            spawnNamePlate();
        }
    }

    /**
     * A LibsDisguises disguise renders itself from its own watcher, independent of the
     * real entity's {@link LivingEntity#setInvisible}. Setting the real mob invisible
     * above does nothing to a disguised mob's visible body - the disguise just keeps
     * standing there in its idle pose, fully overlapping the limb displays this class
     * spawns, which reads as "the animation isn't playing" even though it actually is.
     * Mirror the invisibility onto the disguise's own watcher too so the disguise body
     * vanishes the same way the real (undisguised) body does. No compile-time
     * LibsDisguises dependency here, so this goes through reflection - same approach as
     * {@code skin.DisguiseSkinLookup}.
     */
    private void applyDisguiseHide(Plugin plugin) {
        try {
            if (Bukkit.getPluginManager().getPlugin("LibsDisguises") == null) {
                return;
            }
            Class<?> api = Class.forName("me.libraryaddict.disguise.DisguiseAPI");
            Object disguise = api.getMethod("getDisguise", Entity.class).invoke(null, entity);
            if (disguise == null) {
                return;
            }
            Object watcher = disguise.getClass().getMethod("getWatcher").invoke(disguise);
            if (watcher == null) {
                return;
            }
            Object was = invokeQuiet(watcher, "isInvisible");
            disguiseWasInvisible = was instanceof Boolean b && b;
            watcher.getClass().getMethod("setInvisible", boolean.class).invoke(watcher, true);
            disguiseWatcher = watcher;
        } catch (Throwable t) {
            plugin.getLogger().warning("[AnimationManager] HideController: disguise-hide reflection failed: " + t);
        }
    }

    private void reassertDisguiseHide() {
        if (disguiseWatcher == null) {
            return;
        }
        try {
            Object current = invokeQuiet(disguiseWatcher, "isInvisible");
            if (!(current instanceof Boolean b) || !b) {
                disguiseWatcher.getClass().getMethod("setInvisible", boolean.class).invoke(disguiseWatcher, true);
            }
        } catch (Throwable ignored) {
        }
    }

    private void restoreDisguiseHide() {
        if (disguiseWatcher == null) {
            return;
        }
        try {
            disguiseWatcher.getClass().getMethod("setInvisible", boolean.class).invoke(disguiseWatcher, disguiseWasInvisible);
        } catch (Throwable ignored) {
        } finally {
            disguiseWatcher = null;
        }
    }

    private static @Nullable Object invokeQuiet(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (Throwable ignored) {
            return null;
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
        if ((++age & RESYNC_MASK) != 0) {
            return;
        }
        reassertDisguiseHide();
        if (entity instanceof LivingEntity living && living.isValid()) {
            if (!living.isInvisible()) {
                living.setInvisible(true);
            }
            // Something else (a plugin, a respawn/reload of equipment) could in
            // principle re-equip the real gear mid-animation; keep enforcing the
            // clear on the same slow cadence as the invisibility resync above.
            clearRealGear();
        }
    }

    /**
     * Real armor/weapon snapshot, indexed by {@link EquipmentSlot#ordinal()} so it can
     * be passed straight into {@link GearDisplay#spawn}.
     */
    ItemStack[] gearSnapshot() {
        ItemStack[] out = new ItemStack[EquipmentSlot.values().length];
        for (int i = 0; i < GEAR_SLOTS.length; i++) {
            out[GEAR_SLOTS[i].ordinal()] = savedGear[i];
        }
        return out;
    }

    void restore() {
        removeNamePlate();
        restoreDisguiseHide();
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
            restoreRealGear();
        }
        cosmetics.restore();
    }

    private void clearRealGear() {
        if (!hasGear || !(entity instanceof LivingEntity living) || !living.isValid()) {
            return;
        }
        EntityEquipment equipment = living.getEquipment();
        if (equipment == null) {
            return;
        }
        for (int i = 0; i < GEAR_SLOTS.length; i++) {
            // Only clear a slot that actually held real equipment - a slot whose
            // gear came from the disguise watcher instead was never really equipped
            // here, so there is nothing on the real entity to clear.
            if (savedGear[i] != null && savedFromReal[i]) {
                equipment.setItem(GEAR_SLOTS[i], ItemStack.empty());
            }
        }
    }

    private void restoreRealGear() {
        if (!(entity instanceof LivingEntity living) || !living.isValid()) {
            return;
        }
        EntityEquipment equipment = living.getEquipment();
        if (equipment == null) {
            return;
        }
        for (int i = 0; i < GEAR_SLOTS.length; i++) {
            // Symmetric with clearRealGear(): only write a disguise-sourced item
            // back to the real entity's equipment if it was real to begin with -
            // otherwise this would permanently "really" equip the mob with an item
            // it only ever wore through its disguise (e.g. handing it real armor
            // stats/attributes it was never actually meant to have).
            if (savedGear[i] != null && savedFromReal[i]) {
                equipment.setItem(GEAR_SLOTS[i], savedGear[i]);
            }
        }
        // Undo any max-health clamp that happened while gear-derived attribute
        // modifiers (e.g. MMOItems) were briefly gone - see the class doc comment.
        if (savedHealth >= 0) {
            double max = living.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) != null
                    ? living.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()
                    : living.getHealth();
            living.setHealth(Math.max(0, Math.min(savedHealth, max)));
        }
    }

    /**
     * Checked in this order: the LibsDisguises watcher first (a disguised mob's
     * actually VISIBLE armor/weapon is that overlay, independent of the real
     * entity - see disguiseEquipmentItem()'s own javadoc), then the real entity's
     * own equipment as a fallback. Without the disguise check, a disguised NPC's
     * gear would be invisible to snapshotGear() entirely (entity.getEquipment()
     * reports empty air), so GearDisplay would spawn zero armor/weapon pieces for
     * it - the animation would still play, just visibly "bare" next to the same
     * animation on a real player, where getEquipment() finds the gear directly.
     */
    private boolean snapshotGear() {
        if (!(entity instanceof LivingEntity living)) {
            return false;
        }
        EntityEquipment equipment = living.getEquipment();
        boolean any = false;
        for (int i = 0; i < GEAR_SLOTS.length; i++) {
            ItemStack item = disguiseEquipmentItem(GEAR_SLOTS[i]);
            boolean fromDisguise = item != null && !item.getType().isAir();
            if (!fromDisguise && equipment != null) {
                item = equipment.getItem(GEAR_SLOTS[i]);
            }
            if (item != null && !item.getType().isAir()) {
                savedGear[i] = item.clone();
                savedFromReal[i] = !fromDisguise;
                any = true;
            }
        }
        return any;
    }

    // LibsDisguises' equipment getters vary a little by watcher subtype/version
    // (LivingWatcher exposes getHelmet()/getChestplate()/etc AND a
    // getItemStack(EquipmentSlot) overload depending on build), and this class does
    // not compile against LibsDisguises directly - so this is resolved reflectively,
    // the same defensive style applyDisguiseHide() above already uses.
    private static final java.util.Map<EquipmentSlot, String> DISGUISE_GETTER_NAMES = java.util.Map.of(
            EquipmentSlot.HEAD, "getHelmet",
            EquipmentSlot.CHEST, "getChestplate",
            EquipmentSlot.LEGS, "getLeggings",
            EquipmentSlot.FEET, "getBoots",
            EquipmentSlot.HAND, "getItemInMainHand",
            EquipmentSlot.OFF_HAND, "getItemInOffHand"
    );

    /**
     * Reads one equipment slot off disguiseWatcher (resolved in applyDisguiseHide()
     * above, null if this entity isn't disguised). Returns null (never air) if
     * there is no watcher, the watcher doesn't expose equipment (e.g. a non-living
     * disguise type), or nothing is worn there.
     * <p>
     * This is the actual source of "equipped armor" for a disguised NPC:
     * LibsDisguises' watcher equipment is a presentation-layer overlay independent
     * of the underlying entity's real Bukkit equipment - an NPC can visibly wear a
     * diamond helmet through its disguise while entity.getEquipment() reports
     * empty air.
     */
    private @Nullable ItemStack disguiseEquipmentItem(EquipmentSlot slot) {
        if (disguiseWatcher == null) {
            return null;
        }
        try {
            try {
                Method getItemStack = disguiseWatcher.getClass().getMethod("getItemStack", EquipmentSlot.class);
                Object result = getItemStack.invoke(disguiseWatcher, slot);
                if (result instanceof ItemStack item && !item.getType().isAir()) {
                    return item;
                }
            } catch (Throwable ignored) {
                // Not every LivingWatcher build exposes the generic overload - fall
                // through to the named per-slot getter below.
            }
            String getter = DISGUISE_GETTER_NAMES.get(slot);
            if (getter == null) {
                return null;
            }
            Object result = disguiseWatcher.getClass().getMethod(getter).invoke(disguiseWatcher);
            return result instanceof ItemStack item && !item.getType().isAir() ? item : null;
        } catch (Throwable t) {
            return null;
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
