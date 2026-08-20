package com.gmail.bobason01.runtime;

import org.bukkit.Bukkit;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Reads equipped HMC cosmetic items so they can ride animation bones.
 */
final class HmcGear {

    private static volatile boolean resolved;
    private static Method apiGetUser;
    private static Method getCosmetic;
    private static Method getItem;
    private static Object[] slots;

    private HmcGear() {
    }

    static EnumMap<EquipmentSlot, ItemStack> items(UUID id) {
        EnumMap<EquipmentSlot, ItemStack> out = new EnumMap<>(EquipmentSlot.class);
        resolve();
        if (apiGetUser == null) {
            return out;
        }
        try {
            Object user = apiGetUser.invoke(null, id);
            if (user == null) {
                return out;
            }
            if (slots != null && getCosmetic != null) {
                for (Object slot : slots) {
                    Object cosmetic = getCosmetic.invoke(user, slot);
                    ItemStack item = itemOf(cosmetic);
                    EquipmentSlot mapped = mapSlot(String.valueOf(slot));
                    if (mapped != null && item != null && !item.getType().isAir()) {
                        out.put(mapped, item.clone());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static @Nullable ItemStack itemOf(Object cosmetic) {
        if (cosmetic == null || getItem == null) {
            return null;
        }
        try {
            Object value = getItem.invoke(cosmetic);
            return value instanceof ItemStack stack ? stack : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static @Nullable EquipmentSlot mapSlot(String raw) {
        String name = raw.toUpperCase();
        if (name.contains("HELMET") || name.contains("HAT") || name.contains("HEAD")) {
            return EquipmentSlot.HEAD;
        }
        if (name.contains("CHEST") || name.contains("BACKPACK") || name.contains("BACK") || name.contains("BODY")) {
            return EquipmentSlot.CHEST;
        }
        if (name.contains("LEG")) {
            return EquipmentSlot.LEGS;
        }
        if (name.contains("BOOT") || name.contains("FOOT") || name.contains("FEET") || name.contains("SHOE")) {
            return EquipmentSlot.FEET;
        }
        if (name.contains("OFF") || name.contains("SHIELD")) {
            return EquipmentSlot.OFF_HAND;
        }
        if (name.contains("HAND") || name.contains("WEAPON") || name.contains("ITEM")) {
            return EquipmentSlot.HAND;
        }
        return null;
    }

    private static void resolve() {
        if (resolved) {
            return;
        }
        synchronized (HmcGear.class) {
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
                apiGetUser = api.getMethod("getUser", UUID.class);
                Class<?> slotClass = Class.forName("com.hibiscusmc.hmccosmetics.cosmetic.CosmeticSlot");
                slots = slotClass.getEnumConstants();
                getCosmetic = find(user, "getCosmetic", slotClass);
                Class<?> cosmetic = Class.forName("com.hibiscusmc.hmccosmetics.cosmetic.Cosmetic");
                getItem = first(cosmetic, "getItem", "getItemStack", "getColoredItem", "item");
            } catch (Throwable ignored) {
            }
        }
    }

    private static @Nullable Method find(Class<?> type, String name, Class<?> arg) {
        try {
            return type.getMethod(name, arg);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static @Nullable Method first(Class<?> type, String... names) {
        for (String name : names) {
            try {
                return type.getMethod(name);
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }
}
