package com.gmail.bobason01.runtime;

import com.gmail.bobason01.math.Offset;
import com.gmail.bobason01.math.TMath;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.EulerAngle;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Real worn armor following PixelSkin bones. Extra local offset converts the
 * baked right-hand stand origin into helmet/body/leg/boot pivots.
 */
final class GearDisplay {

    private enum PoseKind {
        HEAD, BODY, LEGS, ARM
    }

    private record Attach(LimbType limb, EquipmentSlot source, EquipmentSlot wear, PoseKind pose, double ox, double oy, double oz) {
    }

    private static final Attach[] ATTACH = {
            new Attach(LimbType.HEAD, EquipmentSlot.HEAD, EquipmentSlot.HEAD, PoseKind.HEAD,
                    -LimbType.BASE_X, -1.4375D - LimbType.BASE_Y, -LimbType.BASE_Z),
            new Attach(LimbType.CHEST, EquipmentSlot.CHEST, EquipmentSlot.CHEST, PoseKind.BODY,
                    -LimbType.BASE_X, -1.02D - LimbType.BASE_Y, -LimbType.BASE_Z),
            new Attach(LimbType.HIP, EquipmentSlot.LEGS, EquipmentSlot.LEGS, PoseKind.LEGS,
                    -LimbType.BASE_X, -0.72D - LimbType.BASE_Y, -LimbType.BASE_Z),
            new Attach(LimbType.HIP, EquipmentSlot.FEET, EquipmentSlot.FEET, PoseKind.LEGS,
                    -LimbType.BASE_X, -0.22D - LimbType.BASE_Y, -LimbType.BASE_Z),
            new Attach(LimbType.RIGHT_ARM, EquipmentSlot.HAND, EquipmentSlot.HAND, PoseKind.ARM, 0, 0, 0),
            new Attach(LimbType.LEFT_ARM, EquipmentSlot.OFF_HAND, EquipmentSlot.HAND, PoseKind.ARM, 0, 0, 0)
    };

    private final Piece[] pieces;
    private final double[] yawed = new double[3];
    private final double[] localOffset = new double[3];

    private GearDisplay(Piece[] pieces) {
        this.pieces = pieces;
    }

    static @Nullable GearDisplay spawn(
            Location worldAt, double bx, double by, double bz, float yaw,
            float[] pos, float[] rot, LimbType[] limbs,
            ItemStack[] gear
    ) {
        List<Piece> built = new ArrayList<>(ATTACH.length);
        for (Attach attach : ATTACH) {
            ItemStack item = gearItem(gear, attach.source);
            int bone = indexOf(limbs, attach.limb);
            if (item == null || bone < 0) {
                continue;
            }
            int o = bone * 3;
            place(worldAt, bx, by, bz, pos[o], pos[o + 1], pos[o + 2], rot[o], rot[o + 1], rot[o + 2], yaw, attach);
            built.add(new Piece(attach, bone, spawnStand(worldAt, attach, item, rot[o], rot[o + 1], rot[o + 2])));
        }
        if (built.isEmpty()) {
            return null;
        }
        return new GearDisplay(built.toArray(new Piece[0]));
    }

    void update(double bx, double by, double bz, float yaw, float[] pos, float[] rot, int poseBase) {
        float sin = TMath.sinDeg(yaw);
        float cos = TMath.cosDeg(yaw);
        for (Piece piece : pieces) {
            ArmorStand stand = piece.stand;
            if (stand == null || !stand.isValid()) {
                continue;
            }
            int o = poseBase + piece.bone * 3;
            Offset.rotateYaw(pos[o], pos[o + 1], pos[o + 2], sin, cos, yawed);
            double x = bx + yawed[0];
            double y = by + yawed[1];
            double z = bz + yawed[2];
            // Rotate the local attach offset by the bone's OWN current pose first (so it
            // stays attached to the bone as it swings through the animation instead of
            // only ever pointing "up" in world space), then by entity yaw like everything
            // else. For zero-offset attaches (bare hand/off-hand) this is a no-op.
            Offset.relative(piece.attach.ox, piece.attach.oy, piece.attach.oz, rot[o], rot[o + 1], rot[o + 2], localOffset);
            Offset.rotateYaw((float) localOffset[0], (float) localOffset[1], (float) localOffset[2], sin, cos, yawed);
            double targetX = x + yawed[0];
            double targetY = y + yawed[1];
            double targetZ = z + yawed[2];
            BoneDisplay.snap(stand, targetX, targetY, targetZ, yaw);
            pose(stand, piece.attach.pose, rot[o], rot[o + 1], rot[o + 2]);
        }
    }

    void despawn() {
        for (Piece piece : pieces) {
            if (piece.stand != null) {
                piece.stand.remove();
                piece.stand = null;
            }
        }
    }

    private static ArmorStand spawnStand(Location at, Attach attach, ItemStack item, double rx, double ry, double rz) {
        final double x = at.getX();
        final double y = at.getY();
        final double z = at.getZ();
        final float yaw = at.getYaw();
        ArmorStand stand = at.getWorld().spawn(at, ArmorStand.class, CreatureSpawnEvent.SpawnReason.CUSTOM, spawned -> {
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
            spawned.addScoreboardTag(BoneDisplay.TAG);
            try {
                spawned.setDisabledSlots(EquipmentSlot.values());
                for (EquipmentSlot slot : EquipmentSlot.values()) {
                    spawned.addEquipmentLock(slot, ArmorStand.LockType.ADDING_OR_CHANGING);
                    spawned.addEquipmentLock(slot, ArmorStand.LockType.REMOVING_OR_CHANGING);
                }
            } catch (Throwable ignored) {
            }
            spawned.getEquipment().setItem(attach.wear, item);
            pose(spawned, attach.pose, rx, ry, rz);
            BoneDisplay.snap(spawned, x, y, z, yaw);
        });
        if (stand != null) {
            BoneDisplay.snap(stand, x, y, z, yaw);
            pose(stand, attach.pose, rx, ry, rz);
        }
        return stand;
    }

    private static void place(Location scratch, double bx, double by, double bz, float px, float py, float pz, float rx, float ry, float rz, float yaw, Attach attach) {
        float sin = TMath.sinDeg(yaw);
        float cos = TMath.cosDeg(yaw);
        double[] bone = new double[3];
        double[] local = new double[3];
        double[] extra = new double[3];
        Offset.rotateYaw(px, py, pz, sin, cos, bone);
        // See update()'s matching comment: rotate the local offset by the bone's own
        // pose before applying entity yaw, so the initial spawn position already
        // matches whatever pose the clip is in on frame 0.
        Offset.relative(attach.ox, attach.oy, attach.oz, rx, ry, rz, local);
        Offset.rotateYaw((float) local[0], (float) local[1], (float) local[2], sin, cos, extra);
        scratch.setX(bx + bone[0] + extra[0]);
        scratch.setY(by + bone[1] + extra[1]);
        scratch.setZ(bz + bone[2] + extra[2]);
        scratch.setYaw(yaw);
        scratch.setPitch(0f);
    }

    private static void pose(ArmorStand stand, PoseKind pose, double rx, double ry, double rz) {
        EulerAngle angle = new EulerAngle(rx, ry, rz);
        switch (pose) {
            case HEAD -> stand.setHeadPose(angle);
            case BODY -> stand.setBodyPose(angle);
            case LEGS -> {
                stand.setLeftLegPose(angle);
                stand.setRightLegPose(angle);
            }
            case ARM -> stand.setRightArmPose(angle);
        }
    }

    private static @Nullable ItemStack gearItem(ItemStack[] gear, EquipmentSlot slot) {
        if (slot.ordinal() >= gear.length) {
            return null;
        }
        ItemStack item = gear[slot.ordinal()];
        return item == null || item.getType().isAir() ? null : item;
    }

    private static int indexOf(LimbType[] limbs, LimbType want) {
        for (int i = 0; i < limbs.length; i++) {
            if (limbs[i] == want) {
                return i;
            }
        }
        return -1;
    }

    private static final class Piece {
        final Attach attach;
        final int bone;
        @Nullable ArmorStand stand;

        Piece(Attach attach, int bone, @Nullable ArmorStand stand) {
            this.attach = attach;
            this.bone = bone;
            this.stand = stand;
        }
    }
}
