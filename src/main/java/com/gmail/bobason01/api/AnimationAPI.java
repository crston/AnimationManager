package com.gmail.bobason01.api;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.gmail.bobason01.runtime.AnimEngine;
import com.gmail.bobason01.runtime.LimbType;
import com.gmail.bobason01.skin.SkinCache;
import com.gmail.bobason01.util.AnimRef;
import org.bukkit.entity.Entity;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

public final class AnimationAPI {

    private AnimationAPI() {
    }

    private static AnimEngine engine() {
        AnimationManagerPlugin plugin = AnimationManagerPlugin.get();
        if (plugin == null) {
            throw new IllegalStateException("AnimationManager is not enabled");
        }
        return plugin.getAnimEngine();
    }

    /**
     * Resolve a baked clip without spawning entities. Arrays are shared; do not mutate.
     */
    public static @Nullable PackedClip packedClip(@NotNull String modelDotAnim) {
        AnimationManagerPlugin plugin = AnimationManagerPlugin.get();
        if (plugin == null) {
            return null;
        }
        return plugin.getAnimEngine().packedClip(AnimRef.parse(modelDotAnim));
    }

    /**
     * Steve immediately, real skin when ready. {@code onItems} may run twice on the main thread.
     */
    public static void resolveLimbItems(
            @NotNull Entity entity,
            @NotNull PackedClip clip,
            @NotNull Consumer<ItemStack[]> onItems
    ) {
        AnimationManagerPlugin plugin = AnimationManagerPlugin.get();
        if (plugin == null) {
            return;
        }
        SkinCache skins = plugin.getSkinCache();
        skins.resolve(
                entity,
                skin -> onItems.accept(itemsFor(clip, skin, skins.fallback())),
                skin -> onItems.accept(itemsFor(clip, skin, skins.fallback()))
        );
    }

    private static ItemStack[] itemsFor(PackedClip clip, SkinCache.SkinSet skin, ItemStack fallback) {
        int n = clip.boneCount;
        ItemStack[] items = new ItemStack[n];
        String[] keys = clip.limbKeys;
        for (int i = 0; i < n; i++) {
            ItemStack item = fallback;
            if (keys != null && keys[i] != null) {
                try {
                    LimbType limb = LimbType.valueOf(keys[i]);
                    ItemStack mapped = skin.items.get(limb);
                    if (mapped != null) {
                        item = mapped;
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
            items[i] = item;
        }
        return items;
    }

    public static boolean play(@NotNull Entity entity, @NotNull String modelDotAnim) {
        // This overload is the one other plugins (e.g. CinematicManager) reach via
        // reflection. When called that way, any exception thrown here arrives at the
        // caller wrapped in InvocationTargetException, whose getMessage() is always
        // null - so log t (not just t.getMessage()) here, at the point the real
        // exception is still unwrapped, so the actual cause is never lost to a
        // caller that only logs the wrapper's message.
        try {
            return engine().play(entity, AnimRef.parse(modelDotAnim));
        } catch (Throwable t) {
            AnimationManagerPlugin plugin = AnimationManagerPlugin.get();
            if (plugin != null) {
                plugin.getLogger().warning("[AnimationAPI] play(" + entity + ", " + modelDotAnim + ") failed: " + t);
            }
            throw t;
        }
    }

    public static boolean play(@NotNull Entity entity, @NotNull String model, @NotNull String animation) {
        return engine().play(entity, AnimRef.of(model, animation));
    }

    public static boolean repeat(@NotNull Entity entity, @NotNull String modelDotAnim) {
        return engine().playRepeating(entity, AnimRef.parse(modelDotAnim));
    }

    public static boolean repeat(@NotNull Entity entity, @NotNull String model, @NotNull String animation) {
        return engine().playRepeating(entity, AnimRef.of(model, animation));
    }

    public static boolean stop(@NotNull Entity entity) {
        return engine().stop(entity);
    }

    public static boolean isPlaying(@NotNull Entity entity) {
        return engine().isPlaying(entity);
    }
}
