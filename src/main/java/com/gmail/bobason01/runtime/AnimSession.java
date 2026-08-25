package com.gmail.bobason01.runtime;

import com.gmail.bobason01.math.Offset;
import com.gmail.bobason01.math.TMath;
import com.gmail.bobason01.pack.BakedClip;
import com.gmail.bobason01.skin.SkinCache;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

final class AnimSession {

    final Entity entity;
    final String modelId;
    final String clipName;
    final BakedClip clip;
    final double speed;
    final HideController hide;
    private final boolean loop;
    private final BoneDisplay[] displays;
    private final Location loc = new Location(null, 0, 0, 0);
    private final double[] yawed = new double[3];
    private @Nullable GearDisplay gearDisplay;
    private int tick;
    private double carry;
    int spawned;

    AnimSession(Entity entity, String modelId, String clipName, BakedClip clip, double speed, HideController hide, boolean loop) {
        this.entity = entity;
        this.modelId = modelId;
        this.clipName = clipName;
        this.clip = clip;
        this.speed = speed <= 0 ? 1.0D : speed;
        this.hide = hide;
        this.loop = loop;
        this.displays = new BoneDisplay[clip.boneCount];
        for (int i = 0; i < clip.boneCount; i++) {
            displays[i] = new BoneDisplay();
        }
    }

    int spawn(SkinCache.SkinSet skin, ItemStack fallback) {
        Location base = entity.getLocation(loc);
        double bx = base.getX();
        double by = base.getY();
        double bz = base.getZ();
        float yaw = base.getYaw();
        float sin = TMath.sinDeg(yaw);
        float cos = TMath.cosDeg(yaw);
        loc.setYaw(yaw);
        loc.setPitch(0f);
        spawned = 0;
        int bones = clip.boneCount;
        for (int i = 0; i < bones; i++) {
            int o = i * 3;
            poseInto(i, o, bx, by, bz, sin, cos, yaw);
            displays[i].spawn(loc, itemFor(i, skin, fallback), clip.rot[o], clip.rot[o + 1], clip.rot[o + 2]);
            spawned++;
        }
        // Ride the same baked bone positions/rotations with the player's real armor
        // so it moves together with the PixelSkin animation instead of staying
        // frozen on the (hidden) real body.
        if (hide != null) {
            gearDisplay = GearDisplay.spawn(loc, bx, by, bz, yaw, clip.pos, clip.rot, clip.limbOf, hide.gearSnapshot());
        }
        return spawned;
    }

    void refreshSkin(SkinCache.SkinSet skin, ItemStack fallback) {
        for (int i = 0; i < clip.boneCount; i++) {
            if (displays[i].alive()) {
                displays[i].applyItem(itemFor(i, skin, fallback));
            }
        }
    }

    boolean tick() {
        if (!entity.isValid()) {
            return false;
        }
        if (!(entity instanceof Player) && entity instanceof LivingEntity living && living.isDead()) {
            return false;
        }
        if (hide != null) {
            hide.tick();
        }
        carry += speed;
        int step = (int) carry;
        if (step != 0) {
            carry -= step;
            tick += step;
        }
        if (!loop && clip.finished(tick)) {
            return false;
        }
        if (tick >= clip.ticks) {
            tick = loop || clip.loop == BakedClip.LoopMode.LOOP ? tick % clip.ticks : clip.ticks - 1;
        }
        Location base = entity.getLocation(loc);
        double bx = base.getX();
        double by = base.getY();
        double bz = base.getZ();
        float yaw = base.getYaw();
        float sin = TMath.sinDeg(yaw);
        float cos = TMath.cosDeg(yaw);
        loc.setYaw(yaw);
        loc.setPitch(0f);
        int bones = clip.boneCount;
        float[] rot = clip.rot;
        boolean[] hidden = clip.hidden;
        int poseBase = tick * bones * 3;
        int hideBase = tick * bones;
        for (int i = 0; i < bones; i++) {
            BoneDisplay display = displays[i];
            if (!display.alive()) {
                continue;
            }
            int o = poseBase + i * 3;
            poseInto(i, o, bx, by, bz, sin, cos, yaw);
            display.update(loc, yaw, rot[o], rot[o + 1], rot[o + 2], hidden[hideBase + i]);
        }
        if (gearDisplay != null) {
            gearDisplay.update(bx, by, bz, yaw, clip.pos, rot, poseBase);
        }
        return true;
    }

    void destroy() {
        for (BoneDisplay display : displays) {
            display.despawn();
        }
        if (gearDisplay != null) {
            gearDisplay.despawn();
            gearDisplay = null;
        }
        if (hide != null) {
            hide.restore();
        }
    }

    private void poseInto(int bone, int o, double bx, double by, double bz, float sin, float cos, float yaw) {
        Offset.rotateYaw(clip.pos[o], clip.pos[o + 1], clip.pos[o + 2], sin, cos, yawed);
        loc.setX(bx + yawed[0]);
        loc.setY(by + yawed[1]);
        loc.setZ(bz + yawed[2]);
        loc.setYaw(yaw);
        loc.setPitch(0f);
    }

    private ItemStack itemFor(int bone, SkinCache.SkinSet skin, ItemStack fallback) {
        LimbType limb = clip.limbOf[bone];
        if (limb != null) {
            ItemStack item = skin.items.get(limb);
            if (item != null) {
                return item;
            }
        }
        return fallback;
    }
}
