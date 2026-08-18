package com.gmail.bobason01.skin;

import com.gmail.bobason01.AnimationManagerPlugin;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

public final class PixelPackGenerator {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String STAMP_VERSION = "2";
    private static final Map<String, float[][]> DEFAULT_DISPLAY = Map.ofEntries(
            Map.entry("head", new float[][]{{90, 180, 0}, {-1, -2, 17.5f}, {0.9375f, 0.9375f, 0.9375f}}),
            Map.entry("chest", new float[][]{{90, 180, 0}, {-1, -2, 13.75f}, {0.9375f, 0.95f, 0.9375f}}),
            Map.entry("hip", new float[][]{{90, 180, 0}, {-1, -2, 13.75f}, {0.9375f, 0.9375f, 0.9375f}}),
            Map.entry("arm_right_upper", new float[][]{{90, 180, 0}, {-0.375f, -2, 11.5f}, {0.9375f, 0.9333333f, 0.9375f}}),
            Map.entry("arm_left_upper", new float[][]{{90, 180, 0}, {-1.625f, -2, 11.5f}, {0.9375f, 0.9333333f, 0.9375f}}),
            Map.entry("arm_right_lower", new float[][]{{90, 180, 0}, {-1, -2, 10}, {0.9375f, 0.8666667f, 0.9375f}}),
            Map.entry("arm_left_lower", new float[][]{{90, 180, 0}, {-1, -2, 10}, {0.9375f, 0.8666667f, 0.9375f}}),
            Map.entry("arm_right_upper_slim", new float[][]{{90, 180, 0}, {-0.59375f, -2, 11.5f}, {0.9375f, 0.9333333f, 0.9375f}}),
            Map.entry("arm_left_upper_slim", new float[][]{{90, 180, 0}, {-1.40625f, -2, 11.5f}, {0.9375f, 0.9333333f, 0.9375f}}),
            Map.entry("arm_right_lower_slim", new float[][]{{90, 180, 0}, {-1, -2, 10}, {0.9375f, 0.8666667f, 0.9375f}}),
            Map.entry("arm_left_lower_slim", new float[][]{{90, 180, 0}, {-1, -2, 10}, {0.9375f, 0.8666667f, 0.9375f}}),
            Map.entry("leg_right_upper", new float[][]{{90, 180, 0}, {-1, -2, 10}, {0.9375f, 0.9333333f, 0.9375f}}),
            Map.entry("leg_left_upper", new float[][]{{90, 180, 0}, {-1, -2, 10}, {0.9375f, 0.9333333f, 0.9375f}}),
            Map.entry("leg_right_lower", new float[][]{{90, 180, 0}, {-1, -2, 10}, {0.9375f, 0.9333333f, 0.9375f}}),
            Map.entry("leg_left_lower", new float[][]{{90, 180, 0}, {-1, -2, 10}, {0.9375f, 0.9333333f, 0.9375f}})
    );

    private final AnimationManagerPlugin plugin;

    public PixelPackGenerator(AnimationManagerPlugin plugin) {
        this.plugin = plugin;
    }

    public void generateAsync() {
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, this::generate);
    }

    public void generate() {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("pixel-skin.generate-pack", true)) {
            return;
        }
        String namespace = cfg.getString("pixel-skin.namespace", "animationmanager");
        int packFormat = cfg.getInt("pixel-skin.pack-format", 46);
        boolean flip = cfg.getBoolean("pixel-skin.flip-front", false);
        String stamp = STAMP_VERSION + "|" + namespace + "|" + packFormat + "|" + flip;
        Path packDir = plugin.getDataFolder().toPath().resolve("item-model-pack");
        Path stampFile = packDir.resolve(".am-stamp");
        Path zipFile = plugin.getDataFolder().toPath().resolve("item-model-pack.zip");
        try {
            if (Files.exists(stampFile) && Files.exists(zipFile) && stamp.equals(Files.readString(stampFile).trim())) {
                plugin.getLogger().info("PixelSkin item-model pack already generated.");
                return;
            }
            plugin.getLogger().info("Generating PixelSkin item-model pack (this is one-time)...");
            delete(packDir);
            Path asset = packDir.resolve("assets").resolve(namespace);
            Path modelsDir = asset.resolve("models/item");
            Path itemsDir = asset.resolve("items");
            Path texturesDir = asset.resolve("textures/item");
            Files.createDirectories(modelsDir);
            Files.createDirectories(itemsDir);
            Files.createDirectories(texturesDir);
            writeWhite(texturesDir.resolve("white.png"));
            writeJson(modelsDir.resolve("_empty.json"), emptyModel(namespace));
            writeJson(modelsDir.resolve("cube.json"), cubeModel(namespace));
            writeJson(itemsDir.resolve("cube.json"), cubeItemDef(namespace));
            writeJson(packDir.resolve("pack.mcmeta"), packMcmeta(packFormat));
            for (PixelPartSpec.PartDef part : PixelPartSpec.parts().values()) {
                writePart(part, namespace, modelsDir, itemsDir, flip);
            }
            zip(packDir, zipFile);
            Files.writeString(stampFile, stamp);
            plugin.getLogger().info("PixelSkin pack ready: " + zipFile + " — merge this into the server resource pack.");
        } catch (IOException e) {
            plugin.getLogger().warning("Failed generating PixelSkin pack: " + e.getMessage());
        }
    }

    private void writePart(PixelPartSpec.PartDef part, String namespace, Path modelsDir, Path itemsDir, boolean flip) throws IOException {
        int total = part.totalPixels();
        JsonObject display = display(part.name());
        JsonObject baseModel = new JsonObject();
        baseModel.add("textures", textures(namespace));
        JsonArray elements = new JsonArray();
        for (PixelPartSpec.PixelCube cube : part.cubes(false)) {
            elements.add(cube6(cube, flip));
        }
        baseModel.add("elements", elements);
        baseModel.addProperty("gui_light", "front");
        baseModel.add("display", display);
        writeJson(modelsDir.resolve(part.name() + ".json"), baseModel);

        JsonObject proto = new JsonObject();
        proto.add("textures", textures(namespace));
        proto.addProperty("gui_light", "front");
        proto.add("display", display);
        writeJson(modelsDir.resolve(part.name() + "_proto.json"), proto);

        for (PixelPartSpec.PixelCube cube : part.cubes(true)) {
            JsonObject overlay = new JsonObject();
            overlay.addProperty("parent", namespace + ":item/" + part.name() + "_proto");
            JsonArray overlayElements = new JsonArray();
            overlayElements.add(cubeOutward(cube, flip));
            overlay.add("elements", overlayElements);
            writeJson(modelsDir.resolve(part.name() + "_o" + cube.index + ".json"), overlay);
        }

        JsonArray models = new JsonArray();
        JsonObject base = new JsonObject();
        base.addProperty("type", "minecraft:model");
        base.addProperty("model", namespace + ":item/" + part.name());
        base.add("tints", tints(0, total));
        models.add(base);
        for (int i = 0; i < total; i++) {
            JsonObject condition = new JsonObject();
            condition.addProperty("type", "minecraft:condition");
            condition.addProperty("property", "minecraft:custom_model_data");
            condition.addProperty("index", i);
            JsonObject onTrue = new JsonObject();
            onTrue.addProperty("type", "minecraft:model");
            onTrue.addProperty("model", namespace + ":item/" + part.name() + "_o" + i);
            onTrue.add("tints", tints(total + i, 1));
            condition.add("on_true", onTrue);
            JsonObject onFalse = new JsonObject();
            onFalse.addProperty("type", "minecraft:model");
            onFalse.addProperty("model", namespace + ":item/_empty");
            condition.add("on_false", onFalse);
            models.add(condition);
        }
        JsonObject composite = new JsonObject();
        composite.addProperty("type", "minecraft:composite");
        composite.add("models", models);
        JsonObject item = new JsonObject();
        item.add("model", composite);
        writeJson(itemsDir.resolve(part.name() + ".json"), item);
    }

    private JsonObject display(String partName) {
        float[][] defaults = DEFAULT_DISPLAY.getOrDefault(partName, new float[][]{{0, 0, 0}, {0, 0, 0}, {1, 1, 1}});
        JsonObject transform = new JsonObject();
        transform.add("rotation", floats(defaults[0]));
        transform.add("translation", floats(defaults[1]));
        transform.add("scale", floats(defaults[2]));
        JsonObject display = new JsonObject();
        display.add("thirdperson_righthand", transform);
        return display;
    }

    private JsonArray floats(float[] values) {
        JsonArray array = new JsonArray();
        for (float value : values) {
            array.add(value);
        }
        return array;
    }

    private JsonArray tints(int start, int count) {
        JsonArray tints = new JsonArray();
        for (int i = 0; i < count; i++) {
            JsonObject tint = new JsonObject();
            tint.addProperty("type", "minecraft:custom_model_data");
            tint.addProperty("index", start + i);
            tint.addProperty("default", -1);
            tints.add(tint);
        }
        return tints;
    }

    private JsonObject textures(String namespace) {
        JsonObject textures = new JsonObject();
        textures.addProperty("tex", namespace + ":item/white");
        textures.addProperty("particle", namespace + ":item/white");
        return textures;
    }

    private JsonObject cube6(PixelPartSpec.PixelCube cube, boolean flip) {
        JsonObject element = new JsonObject();
        element.add("from", coords(flip ? flipCorner(cube.to, cube.from) : cube.from));
        element.add("to", coords(flip ? flipCorner(cube.from, cube.to) : cube.to));
        JsonObject faces = new JsonObject();
        for (String dir : new String[]{"north", "south", "east", "west", "up", "down"}) {
            faces.add(dir, face(cube.index));
        }
        element.add("faces", faces);
        return element;
    }

    private JsonObject cubeOutward(PixelPartSpec.PixelCube cube, boolean flip) {
        JsonObject element = new JsonObject();
        element.add("from", coords(flip ? flipCorner(cube.to, cube.from) : cube.from));
        element.add("to", coords(flip ? flipCorner(cube.from, cube.to) : cube.to));
        JsonObject faces = new JsonObject();
        faces.add(flip ? flipDir(cube.face.outward()) : cube.face.outward(), face(0));
        element.add("faces", faces);
        return element;
    }

    private double[] flipCorner(double[] opposite, double[] corner) {
        return new double[]{16.0D - opposite[0], corner[1], 16.0D - opposite[2]};
    }

    private String flipDir(String direction) {
        return switch (direction) {
            case "north" -> "south";
            case "south" -> "north";
            case "east" -> "west";
            case "west" -> "east";
            default -> direction;
        };
    }

    private JsonObject face(int tintIndex) {
        JsonObject face = new JsonObject();
        JsonArray uv = new JsonArray();
        uv.add(0);
        uv.add(0);
        uv.add(16);
        uv.add(16);
        face.add("uv", uv);
        face.addProperty("texture", "#tex");
        face.addProperty("tintindex", tintIndex);
        return face;
    }

    private JsonArray coords(double[] values) {
        JsonArray array = new JsonArray();
        for (double value : values) {
            array.add(Math.round(value * 10000.0D) / 10000.0D);
        }
        return array;
    }

    private JsonObject cubeModel(String namespace) {
        JsonObject model = new JsonObject();
        model.add("textures", textures(namespace));
        JsonArray elements = new JsonArray();
        JsonObject cube = new JsonObject();
        JsonArray from = new JsonArray();
        from.add(4);
        from.add(4);
        from.add(4);
        JsonArray to = new JsonArray();
        to.add(12);
        to.add(12);
        to.add(12);
        cube.add("from", from);
        cube.add("to", to);
        JsonObject faces = new JsonObject();
        for (String dir : new String[]{"north", "south", "east", "west", "up", "down"}) {
            JsonObject face = new JsonObject();
            JsonArray uv = new JsonArray();
            uv.add(0);
            uv.add(0);
            uv.add(16);
            uv.add(16);
            face.add("uv", uv);
            face.addProperty("texture", "#tex");
            faces.add(dir, face);
        }
        cube.add("faces", faces);
        elements.add(cube);
        model.add("elements", elements);
        return model;
    }

    private JsonObject cubeItemDef(String namespace) {
        JsonObject model = new JsonObject();
        model.addProperty("type", "minecraft:model");
        model.addProperty("model", namespace + ":item/cube");
        JsonObject root = new JsonObject();
        root.add("model", model);
        return root;
    }

    private JsonObject emptyModel(String namespace) {
        JsonObject model = new JsonObject();
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", namespace + ":item/white");
        model.add("textures", textures);
        return model;
    }

    private JsonObject packMcmeta(int packFormat) {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "AnimationManager PixelSkin item-model pack");
        pack.addProperty("pack_format", packFormat);
        JsonObject supported = new JsonObject();
        supported.addProperty("min_inclusive", packFormat);
        supported.addProperty("max_inclusive", 99);
        pack.add("supported_formats", supported);
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        return root;
    }

    private void writeWhite(Path file) throws IOException {
        BufferedImage white = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        white.setRGB(0, 0, 0xFFFFFFFF);
        ImageIO.write(white, "png", file.toFile());
    }

    private void writeJson(Path file, JsonObject json) throws IOException {
        Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
    }

    private void delete(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    private void zip(Path directory, Path zipFile) throws IOException {
        try (OutputStream out = Files.newOutputStream(zipFile);
             ZipOutputStream zip = new ZipOutputStream(out);
             Stream<Path> walk = Files.walk(directory)) {
            for (Path path : walk.filter(Files::isRegularFile).filter(p -> !p.getFileName().toString().equals(".am-stamp")).toList()) {
                zip.putNextEntry(new ZipEntry(directory.relativize(path).toString().replace('\\', '/')));
                Files.copy(path, zip);
                zip.closeEntry();
            }
        }
    }
}
