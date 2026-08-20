package com.gmail.bobason01.runtime;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Hides HMC / passenger cosmetics while the base entity is replaced by limb stands.
 * Backpack stands otherwise stay at the feet and vanish when the entity walks away.
 */
final class CosmeticHider {

    private static volatile boolean resolved;
    private static Method apiGetUser;
    private static Method hideCosmetics;
    private static Method showCosmetics;
    private static Object pluginReason;

    private final Plugin plugin;
    private final Entity entity;
    private final boolean hidHmc;

    CosmeticHider(Plugin plugin, Entity entity) {
        this.plugin = plugin;
        this.entity = entity;
        resolve();
        hidePassengers();
        this.hidHmc = hideHmc();
    }

    void tick() {
        hidePassengers();
    }

    void restore() {
        if (hidHmc) {
            showHmc();
        }
    }

    private void hidePassengers() {
        if (!entity.isValid()) {
            return;
        }
        List<Entity> passengers = new ArrayList<>(entity.getPassengers());
        if (passengers.isEmpty()) {
            return;
        }
        for (Entity passenger : passengers) {
            if (passenger.getScoreboardTags().contains(BoneDisplay.TAG)
                    || passenger.getScoreboardTags().contains(HideController.NAME_TAG)) {
                continue;
            }
            if (passenger instanceof LivingEntity living) {
                living.setInvisible(true);
            }
            for (Player viewer : entity.getWorld().getPlayers()) {
                viewer.hideEntity(plugin, passenger);
            }
        }
    }

    private boolean hideHmc() {
        if (apiGetUser == null) {
            return false;
        }
        try {
            Object user = apiGetUser.invoke(null, entity.getUniqueId());
            if (user == null) {
                return false;
            }
            hideCosmetics.invoke(user, pluginReason);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void showHmc() {
        if (apiGetUser == null) {
            return;
        }
        try {
            Object user = apiGetUser.invoke(null, entity.getUniqueId());
            if (user == null) {
                return;
            }
            showCosmetics.invoke(user, pluginReason);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void resolve() {
        if (resolved) {
            return;
        }
        synchronized (CosmeticHider.class) {
            if (resolved) {
                return;
            }
            resolved = true;
            if (Bukkit.getPluginManager().getPlugin("HMCCosmetics") == null) {
                return;
            }
            try {
                Class<?> api = Class.forName("com.hibiscusmc.hmccosmetics.api.HMCCosmeticsAPI");
                Class<?> user = Class.forName("com.hibiscusmc.hmccosmetics.user.CosmeticUser");
                Class reason = Class.forName("com.hibiscusmc.hmccosmetics.user.CosmeticUser$HiddenReason");
                apiGetUser = api.getMethod("getUser", UUID.class);
                hideCosmetics = user.getMethod("hideCosmetics", reason);
                showCosmetics = user.getMethod("showCosmetics", reason);
                pluginReason = Enum.valueOf(reason, "PLUGIN");
            } catch (Throwable ignored) {
            }
        }
    }
}
