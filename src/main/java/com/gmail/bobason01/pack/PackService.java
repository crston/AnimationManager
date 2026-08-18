package com.gmail.bobason01.pack;

import com.gmail.bobason01.AnimationManagerPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PackService {

    private final AnimationManagerPlugin plugin;
    private Path packDir;
    private @Nullable String defaultPlayerModel;
    private double lookRange = 8.0D;
    private int bakeFps = 20;

    private final Map<String, ModelPack> models = new LinkedHashMap<>();
    private final Map<String, String> lowerIds = new LinkedHashMap<>();

    public PackService(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        var cfg = plugin.getConfig();
        this.packDir = plugin.getDataFolder().toPath().resolve(cfg.getString("pack.folder", "pack"));
        this.defaultPlayerModel = blankToNull(cfg.getString("pack.default-player-model", ""));
        this.lookRange = Math.max(1.0D, cfg.getDouble("pack.look-range", 8.0D));
        this.bakeFps = Math.max(10, cfg.getInt("performance.bake-fps", 20));
        try {
            Files.createDirectories(packDir);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to create pack folder: " + e.getMessage());
        }
        writeReadme();
        models.clear();
        lowerIds.clear();

        List<Path> files = listBbmodels();
        if (files.isEmpty()) {
            plugin.getLogger().warning("No .bbmodel files in " + packDir);
            return;
        }
        for (Path file : files) {
            String id = stripExtension(file.getFileName().toString()).intern();
            try {
                ModelPack pack = BbmodelLoader.load(id, file, bakeFps);
                models.put(id, pack);
                lowerIds.put(id.toLowerCase(Locale.ROOT), id);
                plugin.getLogger().info("Loaded model '" + id + "' " + pack.boneTree() + " clips: " + pack.clipNames());
            } catch (Exception e) {
                plugin.getLogger().warning("Failed loading " + file.getFileName() + ": " + e.getMessage());
            }
        }
        plugin.getLogger().info("Indexed " + models.size() + " pack model(s).");
    }

    public @NotNull Path getPackDir() {
        return packDir;
    }

    public double getLookRange() {
        return lookRange;
    }

    public @Nullable String getDefaultPlayerModel() {
        return defaultPlayerModel;
    }

    public @Nullable ModelPack getModel(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        ModelPack pack = models.get(id);
        if (pack != null) {
            return pack;
        }
        String mapped = lowerIds.get(id.toLowerCase(Locale.ROOT));
        return mapped == null ? null : models.get(mapped);
    }

    public @NotNull List<String> listModelIds() {
        return new ArrayList<>(models.keySet());
    }

    public @NotNull List<String> listAnimations(@Nullable String modelId) {
        if (modelId == null || modelId.isBlank()) {
            Set<String> all = new LinkedHashSet<>();
            for (ModelPack pack : models.values()) {
                all.addAll(pack.clipNames());
            }
            return new ArrayList<>(all);
        }
        ModelPack pack = getModel(modelId);
        return pack == null ? List.of() : new ArrayList<>(pack.clipNames());
    }

    public @NotNull Map<String, Set<String>> snapshot() {
        Map<String, Set<String>> map = new LinkedHashMap<>();
        for (ModelPack pack : models.values()) {
            map.put(pack.id, Set.copyOf(pack.clipNames()));
        }
        return Collections.unmodifiableMap(map);
    }

    public @Nullable String resolveModelForAnimation(@Nullable String preferred, @NotNull String animation) {
        if (preferred != null && !preferred.isBlank()) {
            ModelPack pack = getModel(preferred);
            return pack == null ? preferred : pack.id;
        }
        if (defaultPlayerModel != null) {
            ModelPack def = getModel(defaultPlayerModel);
            if (def != null && def.hasClip(animation)) {
                return def.id;
            }
        }
        for (ModelPack pack : models.values()) {
            if (pack.hasClip(animation)) {
                return pack.id;
            }
        }
        return models.isEmpty() ? null : models.keySet().iterator().next();
    }

    public @Nullable BakedClip resolveClip(@Nullable String modelId, @NotNull String animation) {
        String resolved = resolveModelForAnimation(modelId, animation);
        if (resolved == null) {
            return null;
        }
        ModelPack pack = getModel(resolved);
        return pack == null ? null : pack.clip(animation);
    }

    private List<Path> listBbmodels() {
        if (packDir == null || !Files.isDirectory(packDir)) {
            return List.of();
        }
        List<Path> out = new ArrayList<>();
        try {
            Files.walkFileTree(packDir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bbmodel")) {
                        out.add(file);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            plugin.getLogger().warning("Failed scanning pack: " + e.getMessage());
        }
        out.sort(Path::compareTo);
        return out;
    }

    private void writeReadme() {
        Path readme = packDir.resolve("README.txt");
        if (Files.exists(readme)) {
            try {
                String existing = Files.readString(readme);
                if (!existing.contains("LuxGestures") && !existing.contains("ModelEngine")) {
                    return;
                }
            } catch (IOException ignored) {
                return;
            }
        }
        String text = """
                AnimationManager pack folder
                ============================
                Put Blockbench player-rig .bbmodel files here.
                Bone names should match player limbs:
                  HEAD, CHEST, HIP, RIGHT_ARM, RIGHT_FOREARM, LEFT_ARM, LEFT_FOREARM,
                  RIGHT_LEG, RIGHT_FORELEG, LEFT_LEG, LEFT_FORELEG

                Example:
                  pack/samus.bbmodel   ->  /am play samus.hello
                                           am{m=samus.hello}

                Merge plugins/AnimationManager/item-model-pack.zip into the server resource pack
                so PixelSkin limbs render (otherwise paper items appear).
                """;
        try {
            Files.writeString(readme, text);
        } catch (IOException ignored) {
        }
    }

    private static String stripExtension(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(0, i) : name;
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
