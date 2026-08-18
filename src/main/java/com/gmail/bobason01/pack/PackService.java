package com.gmail.bobason01.pack;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.generator.blueprint.ModelBlueprint;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Loads AnimationManager pack folder bbmodel files into ModelEngine
 * by syncing into MEG blueprints and calling importModels().
 *
 * ModelEngine cannot play a raw pack file by itself; the blueprint must be imported.
 */
public final class PackService {

    private final AnimationManagerPlugin plugin;
    private Path packDir;
    private String megSubfolder = "animationmanager";
    private boolean syncEnabled = true;
    private @Nullable String defaultPlayerModel;
    private boolean autoAttach = true;
    private double lookRange = 8.0D;

    /** modelId -> animation names discovered after import */
    private final Map<String, Set<String>> packModels = new LinkedHashMap<>();

    public PackService(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        var cfg = plugin.getConfig();
        String folderName = cfg.getString("pack.folder", "pack");
        this.packDir = plugin.getDataFolder().toPath().resolve(folderName);
        this.megSubfolder = cfg.getString("pack.modelengine-subfolder", "animationmanager");
        this.syncEnabled = cfg.getBoolean("pack.sync-to-modelengine", true);
        this.defaultPlayerModel = blankToNull(cfg.getString("pack.default-player-model", ""));
        this.autoAttach = cfg.getBoolean("pack.auto-attach-on-play", true);
        this.lookRange = Math.max(1.0D, cfg.getDouble("pack.look-range", 8.0D));

        try {
            Files.createDirectories(packDir);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to create pack folder: " + e.getMessage());
        }

        writeReadmeIfMissing();
        packModels.clear();

        List<Path> bbmodels = listBbmodels();
        if (bbmodels.isEmpty()) {
            plugin.getLogger().warning("No .bbmodel files in " + packDir + " — put Blockbench models there.");
            return;
        }

        plugin.getLogger().info("Found " + bbmodels.size() + " pack model(s) in " + packDir);

        if (syncEnabled) {
            int copied = syncToModelEngine(bbmodels);
            plugin.getLogger().info("Synced " + copied + " model(s) into ModelEngine/" + megSubfolder);
            try {
                ModelEngineAPI.getAPI().getModelGenerator().importModels(false);
                plugin.getLogger().info("Triggered ModelEngine importModels().");
            } catch (Throwable t) {
                plugin.getLogger().severe("ModelEngine importModels failed: " + t.getMessage());
                plugin.getLogger().severe("Run MEG reload manually after placing blueprints.");
            }
        }

        indexImported(bbmodels);
        plugin.getLogger().info("Indexed " + packModels.size() + " pack model id(s) with animations.");
    }

    public @NotNull Path getPackDir() {
        return packDir;
    }

    public double getLookRange() {
        return lookRange;
    }

    public boolean isAutoAttach() {
        return autoAttach;
    }

    public @Nullable String getDefaultPlayerModel() {
        return defaultPlayerModel;
    }

    public @NotNull Map<String, Set<String>> getPackModels() {
        return Collections.unmodifiableMap(packModels);
    }

    public @NotNull List<String> listModelIds() {
        return new ArrayList<>(packModels.keySet());
    }

    public @NotNull List<String> listAnimations(@Nullable String modelId) {
        if (modelId == null || modelId.isBlank()) {
            Set<String> all = new LinkedHashSet<>();
            for (Set<String> anims : packModels.values()) {
                all.addAll(anims);
            }
            return new ArrayList<>(all);
        }
        Set<String> anims = packModels.get(modelId);
        if (anims == null) {
            // fallback: maybe MEG blueprint exists but wasn't indexed as pack
            ModelBlueprint bp = ModelEngineAPI.getBlueprint(modelId);
            if (bp != null && bp.getAnimations() != null) {
                return new ArrayList<>(bp.getAnimations().keySet());
            }
            return List.of();
        }
        return new ArrayList<>(anims);
    }

    public boolean hasModel(@NotNull String modelId) {
        return packModels.containsKey(modelId) || ModelEngineAPI.getBlueprint(modelId) != null;
    }

    public boolean hasAnimation(@NotNull String modelId, @NotNull String animation) {
        Set<String> anims = packModels.get(modelId);
        if (anims != null && containsIgnoreCase(anims, animation)) {
            return true;
        }
        ModelBlueprint bp = ModelEngineAPI.getBlueprint(modelId);
        if (bp == null || bp.getAnimations() == null) {
            return false;
        }
        return bp.getAnimations().containsKey(animation) || containsIgnoreCase(bp.getAnimations().keySet(), animation);
    }

    /**
     * Resolve animation name case-insensitively against a model blueprint.
     */
    public @Nullable String resolveAnimationName(@NotNull String modelId, @NotNull String animation) {
        ModelBlueprint bp = ModelEngineAPI.getBlueprint(modelId);
        if (bp != null && bp.getAnimations() != null) {
            if (bp.getAnimations().containsKey(animation)) {
                return animation;
            }
            for (String key : bp.getAnimations().keySet()) {
                if (key.equalsIgnoreCase(animation)) {
                    return key;
                }
            }
        }
        Set<String> anims = packModels.get(modelId);
        if (anims != null) {
            for (String key : anims) {
                if (key.equalsIgnoreCase(animation)) {
                    return key;
                }
            }
        }
        return null;
    }

    /**
     * Pick a model id that contains the animation. Prefer explicit modelId, then default player model, then first match.
     */
    public @Nullable String resolveModelForAnimation(@Nullable String preferredModel, @NotNull String animation) {
        if (preferredModel != null && !preferredModel.isBlank()) {
            return preferredModel;
        }
        if (defaultPlayerModel != null && hasAnimation(defaultPlayerModel, animation)) {
            return defaultPlayerModel;
        }
        for (Map.Entry<String, Set<String>> e : packModels.entrySet()) {
            if (containsIgnoreCase(e.getValue(), animation)) {
                return e.getKey();
            }
        }
        // last resort: scan all MEG blueprints (expensive, rare)
        for (String id : ModelEngineAPI.getAPI().getModelRegistry().getOrderedId()) {
            ModelBlueprint bp = ModelEngineAPI.getBlueprint(id);
            if (bp != null && bp.getAnimations() != null && containsIgnoreCase(bp.getAnimations().keySet(), animation)) {
                return id;
            }
        }
        return null;
    }

    private void indexImported(List<Path> bbmodels) {
        for (Path file : bbmodels) {
            String modelId = modelIdFromPackFile(file);
            ModelBlueprint bp = ModelEngineAPI.getBlueprint(modelId);
            if (bp == null) {
                // MEG sometimes uses internal name; try file stem only
                String stem = stripExtension(file.getFileName().toString());
                bp = ModelEngineAPI.getBlueprint(stem);
                if (bp != null) {
                    modelId = stem;
                }
            }
            if (bp == null) {
                plugin.getLogger().warning("Pack model not in MEG registry yet: " + modelId
                        + " (file=" + packDir.relativize(file) + "). Check ModelEngine blueprints / reload MEG.");
                packModels.put(modelId, Set.of());
                continue;
            }
            Map<String, ?> anims = bp.getAnimations();
            Set<String> names = anims == null
                    ? Set.of()
                    : anims.keySet().stream().sorted().collect(Collectors.toCollection(LinkedHashSet::new));
            packModels.put(modelId, names);
            plugin.getLogger().info("Pack model '" + modelId + "' animations: " + names);
        }
    }

    private int syncToModelEngine(List<Path> bbmodels) {
        Plugin meg = Bukkit.getPluginManager().getPlugin("ModelEngine");
        if (meg == null) {
            return 0;
        }
        Path destRoot = meg.getDataFolder().toPath().resolve("blueprints").resolve(megSubfolder);
        try {
            Files.createDirectories(destRoot);
        } catch (IOException e) {
            plugin.getLogger().severe("Cannot create MEG blueprints folder: " + e.getMessage());
            return 0;
        }

        int copied = 0;
        for (Path src : bbmodels) {
            Path relative = packDir.relativize(src);
            Path dest = destRoot.resolve(relative.toString());
            try {
                Files.createDirectories(dest.getParent());
                Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
                copied++;
            } catch (IOException e) {
                plugin.getLogger().warning("Failed copying " + relative + ": " + e.getMessage());
            }
        }
        return copied;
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
                    String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (name.endsWith(".bbmodel")) {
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

    private String modelIdFromPackFile(Path file) {
        // MEG import typically uses the file name (without extension) as model id.
        return stripExtension(file.getFileName().toString());
    }

    private void writeReadmeIfMissing() {
        Path readme = packDir.resolve("README.txt");
        if (Files.exists(readme)) {
            return;
        }
        String text = """
                AnimationManager pack folder
                ============================
                Put Blockbench .bbmodel files here (with animations named in the Animate tab).

                Example:
                  pack/wave.bbmodel          -> model id: wave
                  pack/gestures/bow.bbmodel  -> model id: bow

                On /am reload this plugin copies files into:
                  plugins/ModelEngine/blueprints/animationmanager/
                then asks ModelEngine to importModels().

                Commands:
                  /am play <animation> [modelId]    - play on yourself
                  /am target <animation> [modelId]  - play on the entity you look at
                  /am list                          - list pack models & animations

                NOTE: Models must be imported by ModelEngine (resource pack included).
                Raw pack files alone cannot render without MEG.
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
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }

    private static boolean containsIgnoreCase(Set<String> set, String value) {
        for (String s : set) {
            if (s.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }
}
