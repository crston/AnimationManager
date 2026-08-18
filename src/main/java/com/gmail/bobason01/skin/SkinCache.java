package com.gmail.bobason01.skin;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.gmail.bobason01.runtime.LimbType;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.profile.PlayerTextures;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/**
 * Downloads skins once and caches PixelSkin ItemStacks. Playback reuses cached stacks.
 */
public final class SkinCache implements Listener {

    public static final class SkinSet {
        public final boolean slim;
        public final EnumMap<LimbType, ItemStack> items = new EnumMap<>(LimbType.class);

        SkinSet(boolean slim) {
            this.slim = slim;
        }
    }

    private final AnimationManagerPlugin plugin;
    private final HttpClient http;
    private final ConcurrentHashMap<String, SkinSet> cache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CompletableFuture<SkinSet>> inflight = new ConcurrentHashMap<>();
    private SkinSet steve;
    private String namespace = "animationmanager";
    private int maxEntries = 256;
    private ItemStack fallback;
    private boolean pixelSkin = true;
    private final ConcurrentHashMap<UUID, SkinSet> byEntity = new ConcurrentHashMap<>();

    public SkinCache(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
        this.http = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    public void register() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Player player : Bukkit.getOnlinePlayers()) {
            resolve(player, ignored -> {
            });
        }
    }

    public @NotNull ItemStack fallback() {
        if (fallback == null) {
            fallback = new ItemStack(Material.PAPER);
            ItemMeta meta = fallback.getItemMeta();
            NamespacedKey key = NamespacedKey.fromString(namespace + ":cube");
            if (key != null) {
                meta.setItemModel(key);
            }
            fallback.setItemMeta(meta);
        }
        return fallback;
    }

    public void reload() {
        this.namespace = plugin.getConfig().getString("pixel-skin.namespace", "animationmanager");
        this.maxEntries = Math.max(32, plugin.getConfig().getInt("performance.skin-cache-size", 256));
        this.pixelSkin = plugin.getConfig().getBoolean("pixel-skin.enabled", true);
        this.steve = build(defaultSteve(), false);
        this.fallback = null;
        this.byEntity.clear();
        DisguiseSkinLookup.reset();
    }

    public void shutdown() {
        cache.clear();
        inflight.clear();
        byEntity.clear();
    }

    public @NotNull SkinSet steve() {
        if (steve == null) {
            steve = build(defaultSteve(), false);
        }
        return steve;
    }

    public @NotNull SkinSet cachedOrSteve(@NotNull Entity entity) {
        SkinSet set = cache.get(hintOf(entity).key);
        return set != null ? set : steve();
    }

    /**
     * Uses a cached skin immediately. On cache miss, starts with Steve then swaps when the download finishes.
     */
    public void resolve(@NotNull Entity entity, @NotNull Consumer<SkinSet> onMain) {
        resolve(entity, onMain, onMain);
    }

    public void resolve(@NotNull Entity entity, @NotNull Consumer<SkinSet> immediate, @NotNull Consumer<SkinSet> later) {
        if (!pixelSkin) {
            immediate.accept(steve());
            return;
        }
        UUID id = entity.getUniqueId();
        SkinSet bound = byEntity.get(id);
        if (bound != null) {
            immediate.accept(bound);
            return;
        }
        SkinHint hint = hintOf(entity);
        SkinSet hit = cache.get(hint.key);
        if (hit != null) {
            byEntity.put(id, hit);
            immediate.accept(hit);
            return;
        }
        SkinSet fallbackSkin = steve();
        immediate.accept(fallbackSkin);
        if (hint.url == null && hint.file == null) {
            byEntity.put(id, fallbackSkin);
            return;
        }
        inflight.computeIfAbsent(hint.key, k -> CompletableFuture.supplyAsync(() -> load(hint)))
                .whenComplete((set, err) -> {
                    SkinSet ready = set != null ? set : steve();
                    trim();
                    cache.put(hint.key, ready);
                    inflight.remove(hint.key);
                    byEntity.put(id, ready);
                    Bukkit.getScheduler().runTask(plugin, () -> later.accept(ready));
                });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        resolve(event.getPlayer(), ignored -> {
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        byEntity.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onRemove(EntityRemoveEvent event) {
        byEntity.remove(event.getEntity().getUniqueId());
    }

    private SkinSet load(SkinHint hint) {
        try {
            if (hint.file != null) {
                try (InputStream in = Files.newInputStream(hint.file)) {
                    BufferedImage image = ImageIO.read(in);
                    if (image != null) {
                        return build(image, hint.slim);
                    }
                }
            }
            if (hint.url != null) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(hint.url))
                        .timeout(Duration.ofMillis(plugin.getConfig().getLong("performance.skin-download-timeout-ms", 4000L)))
                        .header("User-Agent", "AnimationManager")
                        .GET()
                        .build();
                HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    try (InputStream in = response.body()) {
                        BufferedImage image = ImageIO.read(in);
                        if (image != null) {
                            return build(image, hint.slim);
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return steve();
    }

    private SkinSet build(BufferedImage image, boolean slim) {
        Map<LimbType, PixelSkinData> data = PixelSkinGenerator.generate(image, slim, namespace);
        SkinSet set = new SkinSet(slim);
        for (var e : data.entrySet()) {
            set.items.put(e.getKey(), toItem(e.getValue()));
        }
        return set;
    }

    private ItemStack toItem(PixelSkinData data) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        NamespacedKey key = NamespacedKey.fromString(data.itemModel);
        if (key != null) {
            meta.setItemModel(key);
        }
        CustomModelDataComponent component = meta.getCustomModelDataComponent();
        ArrayList<Color> colors = new ArrayList<>(data.colors.length);
        for (int color : data.colors) {
            colors.add(Color.fromRGB(color & 0xFFFFFF));
        }
        component.setColors(colors);
        ArrayList<Boolean> flags = new ArrayList<>(data.flags.length);
        for (boolean flag : data.flags) {
            flags.add(flag);
        }
        component.setFlags(flags);
        meta.setCustomModelDataComponent(component);
        item.setItemMeta(meta);
        return item;
    }

    private void trim() {
        if (cache.size() < maxEntries) {
            return;
        }
        var it = cache.entrySet().iterator();
        int remove = cache.size() - maxEntries + 16;
        while (remove-- > 0 && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private SkinHint hintOf(Entity entity) {
        DisguiseSkinLookup.Hit disguise = DisguiseSkinLookup.find(entity);
        if (disguise != null) {
            return new SkinHint(disguise.key(), disguise.url(), disguise.file(), disguise.slim());
        }
        if (entity instanceof Player player) {
            PlayerTextures textures = player.getPlayerProfile().getTextures();
            URL url = textures.getSkin();
            boolean slim = textures.getSkinModel() == PlayerTextures.SkinModel.SLIM;
            if (url != null) {
                return new SkinHint(url.toString() + "|" + slim, url.toString(), null, slim);
            }
        }
        SkinHint mannequin = mannequinHint(entity);
        if (mannequin != null) {
            return mannequin;
        }
        String mythic = mythicSkin(entity);
        if (mythic != null) {
            boolean url = mythic.startsWith("http://") || mythic.startsWith("https://");
            if (url) {
                return new SkinHint("mythic:" + mythic, mythic, null, false);
            }
            return new SkinHint("name:" + mythic, "https://minotar.net/skin/" + mythic, null, false);
        }
        if (entity instanceof Player player) {
            String uuid = player.getUniqueId().toString().replace("-", "");
            boolean slim = player.getPlayerProfile().getTextures().getSkinModel() == PlayerTextures.SkinModel.SLIM;
            return new SkinHint("crafatar:" + uuid + "|" + slim, "https://crafatar.com/skins/" + uuid, null, slim);
        }
        return new SkinHint("steve", null, null, false);
    }

    private @Nullable SkinHint mannequinHint(Entity entity) {
        try {
            if (!(entity instanceof org.bukkit.entity.Mannequin mannequin)) {
                return null;
            }
            var profile = mannequin.getProfile();
            if (profile == null) {
                return null;
            }
            String name = profile.name();
            if (name != null && !name.isBlank()) {
                return new SkinHint("name:" + name, "https://minotar.net/skin/" + name, null, false);
            }
            UUID uuid = profile.uuid();
            if (uuid != null) {
                String raw = uuid.toString().replace("-", "");
                return new SkinHint("crafatar:" + raw, "https://crafatar.com/skins/" + raw, null, false);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private @Nullable String mythicSkin(Entity entity) {
        try {
            if (Bukkit.getPluginManager().getPlugin("MythicMobs") == null) {
                return null;
            }
            var inst = io.lumine.mythic.bukkit.MythicBukkit.inst();
            var mob = inst.getMobManager().getActiveMob(entity.getUniqueId());
            if (mob.isEmpty()) {
                return null;
            }
            var cfg = mob.get().getType().getConfig();
            String[] keys = {
                    "Options.Skin",
                    "MannequinOptions.Player",
                    "MannequinOptions.Skin",
                    "Disguise.Skin",
                    "Disguise.Player"
            };
            for (String key : keys) {
                String skin = cfg.getString(key);
                if (skin != null && !skin.isBlank()) {
                    return skin;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static BufferedImage defaultSteve() {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        fill(image, 8, 8, 8, 8, 0xFFB5835A);
        fill(image, 20, 20, 8, 12, 0xFF00AAAA);
        fill(image, 44, 20, 4, 12, 0xFFB5835A);
        fill(image, 36, 52, 4, 12, 0xFFB5835A);
        fill(image, 4, 20, 4, 12, 0xFF3D5A99);
        fill(image, 20, 52, 4, 12, 0xFF3D5A99);
        fill(image, 8, 0, 8, 8, 0xFF2E2218);
        return image;
    }

    private static void fill(BufferedImage image, int x, int y, int w, int h, int argb) {
        for (int ix = 0; ix < w; ix++) {
            for (int iy = 0; iy < h; iy++) {
                image.setRGB(x + ix, y + iy, argb);
            }
        }
    }

    private record SkinHint(String key, @Nullable String url, @Nullable Path file, boolean slim) {
    }
}
