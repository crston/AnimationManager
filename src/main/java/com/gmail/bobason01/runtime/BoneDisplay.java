package com.gmail.bobason01.runtime;

import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.EulerAngle;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * Invisible armor stand holding a PixelSkin item-model in the right hand.
 * Position is snapped with no client interpolation so limbs do not fly in from far away.
 */
final class BoneDisplay {

    static final String TAG = "am_limb";

    private static volatile Method getHandle;
    private static volatile Method moveTo;
    private static volatile Method setOld;
    private static volatile boolean resolved;

    private static void resolve(ArmorStand stand) {
        if (resolved) {
            return;
        }
        synchronized (BoneDisplay.class) {
            if (resolved) {
                return;
            }
            try {
                Method handle = stand.getClass().getMethod("getHandle");
                Object nms = handle.invoke(stand);
                Method move = findMove(nms.getClass());
                Method old = findNoArg(nms.getClass(), "setOldPosAndRot", "setOldPosRot", "applyAndSetOldPosAndRot");
                if (move != null) {
                    getHandle = handle;
                    moveTo = move;
                    setOld = old;
                }
            } catch (Throwable ignored) {
            }
            resolved = true;
        }
    }

    private static @Nullable Method findNoArg(Class<?> type, String... names) {
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            for (String name : names) {
                try {
                    return cursor.getMethod(name);
                } catch (NoSuchMethodException ignored) {
                }
            }
            cursor = cursor.getSuperclass();
        }
        return null;
    }

    private static @Nullable Method findMove(Class<?> type) {
        Class<?> cursor = type;
        while (cursor != null && cursor != Object.class) {
            for (String name : new String[]{"moveTo", "absMoveTo", "snapTo"}) {
                try {
                    return cursor.getMethod(name, double.class, double.class, double.class, float.class, float.class);
                } catch (NoSuchMethodException ignored) {
                }
            }
            cursor = cursor.getSuperclass();
        }
        return null;
    }

    private @Nullable ArmorStand stand;
    private @Nullable ItemStack item;
    private boolean holding;

    void spawn(Location at, ItemStack item, double rx, double ry, double rz) {
        despawn();
        this.item = item;
        this.holding = item != null && !item.getType().isAir();
        final double x = at.getX();
        final double y = at.getY();
        final double z = at.getZ();
        final float yaw = at.getYaw();
        stand = at.getWorld().spawn(at, ArmorStand.class, CreatureSpawnEvent.SpawnReason.CUSTOM, spawned -> {
            spawned.setPersistent(false);
            spawned.setInvisible(true);
            spawned.setCustomNameVisible(false);
            spawned.customName(null);
            spawned.setMarker(false);
            spawned.setGravity(false);
            spawned.setSilent(true);
            spawned.setBasePlate(false);
            spawned.setArms(true);
            spawned.setSmall(false);
            spawned.setInvulnerable(true);
            spawned.setCollidable(false);
            spawned.setCanPickupItems(false);
            spawned.setRemoveWhenFarAway(false);
            spawned.addScoreboardTag(TAG);
            try {
                spawned.setDisabledSlots(EquipmentSlot.values());
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    spawned.addEquipmentLock(slot, ArmorStand.LockType.ADDING_OR_CHANGING);
                    spawned.addEquipmentLock(slot, ArmorStand.LockType.REMOVING_OR_CHANGING);
                }
            } catch (Throwable ignored) {
                spawned.setDisabledSlots(
                        EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
                        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
                );
            }
            if (this.item != null) {
                spawned.getEquipment().setItemInMainHand(this.item);
            }
            spawned.setRightArmPose(new EulerAngle(rx, ry, rz));
            snap(spawned, x, y, z, yaw);
        });
        if (stand != null) {
            snap(stand, x, y, z, yaw);
            stand.setRightArmPose(new EulerAngle(rx, ry, rz));
        }
    }

    boolean alive() {
        return stand != null && stand.isValid();
    }

    void applyItem(ItemStack item) {
        this.item = item;
        this.holding = item != null && !item.getType().isAir();
        if (stand != null && stand.isValid()) {
            stand.getEquipment().setItemInMainHand(this.item);
        }
    }

    void update(Location at, float yaw, double rx, double ry, double rz, boolean hideItem) {
        ArmorStand current = stand;
        if (current == null || !current.isValid()) {
            return;
        }
        snap(current, at.getX(), at.getY(), at.getZ(), yaw);
        current.setRightArmPose(new EulerAngle(rx, ry, rz));
        if (hideItem) {
            if (holding) {
                current.getEquipment().setItemInMainHand(null);
                holding = false;
            }
        } else if (!holding && item != null) {
            current.getEquipment().setItemInMainHand(item);
            holding = true;
        }
    }

    void despawn() {
        if (stand != null) {
            stand.remove();
            stand = null;
        }
        holding = false;
    }

    static void snap(ArmorStand stand, double x, double y, double z, float yaw) {
        resolve(stand);
        Method handle = getHandle;
        Method move = moveTo;
        if (handle != null && move != null) {
            try {
                Object nms = handle.invoke(stand);
                move.invoke(nms, x, y, z, yaw, 0f);
                if (setOld != null) {
                    setOld.invoke(nms);
                }
                stand.setRotation(yaw, 0f);
                return;
            } catch (Throwable ignored) {
            }
        }
        Location dest = stand.getLocation();
        dest.setX(x);
        dest.setY(y);
        dest.setZ(z);
        dest.setYaw(yaw);
        dest.setPitch(0f);
        stand.teleport(dest);
        stand.setRotation(yaw, 0f);
    }
}
