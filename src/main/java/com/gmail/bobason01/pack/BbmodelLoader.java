package com.gmail.bobason01.pack;

import com.gmail.bobason01.runtime.LimbType;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class BbmodelLoader {

    private BbmodelLoader() {
    }

    static ModelPack load(String id, Path file, int bakeFps) throws IOException {
        JsonObject root;
        try (Reader reader = Files.newBufferedReader(file)) {
            root = JsonParser.parseReader(reader).getAsJsonObject();
        }
        if (root.has("groups")) {
            root = convertV5(root);
        }
        List<BoneDef> bones = new ArrayList<>();
        if (root.has("outliner") && root.get("outliner").isJsonArray()) {
            for (JsonElement element : root.getAsJsonArray("outliner")) {
                if (element.isJsonObject()) {
                    bones.add(readBone(0, 0, 0, element.getAsJsonObject()));
                }
            }
        }
        Map<String, BakedClip> clips = new LinkedHashMap<>();
        Map<String, String> lower = new LinkedHashMap<>();
        if (root.has("animations")) {
            JsonElement anims = root.get("animations");
            if (anims.isJsonArray()) {
                for (JsonElement element : anims.getAsJsonArray()) {
                    ClipBaker.RawClip raw = readAnimation(element.getAsJsonObject());
                    BakedClip baked = ClipBaker.bake(bones, raw, bakeFps);
                    clips.put(raw.name, baked);
                    lower.put(raw.name.toLowerCase(Locale.ROOT), raw.name);
                }
            } else if (anims.isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : anims.getAsJsonObject().entrySet()) {
                    JsonObject obj = e.getValue().getAsJsonObject();
                    if (!obj.has("name")) {
                        obj.addProperty("name", e.getKey());
                    }
                    ClipBaker.RawClip raw = readAnimation(obj);
                    BakedClip baked = ClipBaker.bake(bones, raw, bakeFps);
                    clips.put(raw.name, baked);
                    lower.put(raw.name.toLowerCase(Locale.ROOT), raw.name);
                }
            }
        }
        return new ModelPack(id.intern(), bones, clips, lower);
    }

    private static BoneDef readBone(double parentAbsX, double parentAbsY, double parentAbsZ, JsonObject json) {
        String name = json.get("name").getAsString();
        double absX = 0, absY = 0, absZ = 0;
        if (json.has("origin") && json.get("origin").isJsonArray()) {
            JsonArray array = json.getAsJsonArray("origin");
            absX = -array.get(0).getAsDouble() * 0.0625D;
            absY = array.get(1).getAsDouble() * 0.0625D;
            absZ = -array.get(2).getAsDouble() * 0.0625D;
        }
        double rx = 0, ry = 0, rz = 0;
        if (json.has("rotation") && json.get("rotation").isJsonArray()) {
            JsonArray array = json.getAsJsonArray("rotation");
            rx = Math.toRadians(array.get(0).getAsDouble());
            ry = Math.toRadians(array.get(1).getAsDouble());
            rz = Math.toRadians(array.get(2).getAsDouble());
        }
        BoneDef bone = new BoneDef(
                name,
                absX - parentAbsX,
                absY - parentAbsY,
                absZ - parentAbsZ,
                rx, ry, rz,
                LimbType.of(name)
        );
        if (json.has("children") && json.get("children").isJsonArray()) {
            for (JsonElement child : json.getAsJsonArray("children")) {
                if (child.isJsonObject()) {
                    bone.children.add(readBone(absX, absY, absZ, child.getAsJsonObject()));
                }
            }
        }
        return bone;
    }

    private static ClipBaker.RawClip readAnimation(JsonObject json) {
        ClipBaker.RawClip raw = new ClipBaker.RawClip();
        raw.name = json.get("name").getAsString().intern();
        if (json.has("loop")) {
            var loopEl = json.get("loop");
            if (loopEl.isJsonPrimitive() && loopEl.getAsJsonPrimitive().isBoolean()) {
                raw.loop = loopEl.getAsBoolean() ? BakedClip.LoopMode.LOOP : BakedClip.LoopMode.ONCE;
            } else {
                String loop = loopEl.getAsString();
                if (loop.equalsIgnoreCase("loop") || loop.equalsIgnoreCase("true")) {
                    raw.loop = BakedClip.LoopMode.LOOP;
                } else if (loop.equalsIgnoreCase("hold")) {
                    raw.loop = BakedClip.LoopMode.HOLD;
                } else {
                    raw.loop = BakedClip.LoopMode.ONCE;
                }
            }
        } else {
            raw.loop = BakedClip.LoopMode.HOLD;
        }
        if (json.has("length")) {
            raw.length = json.get("length").getAsDouble();
        }
        if (!json.has("animators") || !json.get("animators").isJsonObject()) {
            return raw;
        }
        for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("animators").entrySet()) {
            JsonObject bone = entry.getValue().getAsJsonObject();
            if (bone.has("type") && !"bone".equals(bone.get("type").getAsString())) {
                continue;
            }
            if (!bone.has("keyframes")) {
                continue;
            }
            String boneName = bone.has("name") ? bone.get("name").getAsString() : entry.getKey();
            ClipBaker.BoneTracks tracks = raw.tracks.computeIfAbsent(boneName, k -> new ClipBaker.BoneTracks());
            for (JsonElement kf : bone.getAsJsonArray("keyframes")) {
                JsonObject key = kf.getAsJsonObject();
                if (!key.has("channel") || !key.has("data_points") || !key.has("time")) {
                    continue;
                }
                String channel = key.get("channel").getAsString();
                JsonArray points = key.getAsJsonArray("data_points");
                if (points.isEmpty() || !points.get(0).isJsonObject()) {
                    continue;
                }
                JsonObject data = points.get(0).getAsJsonObject();
                double time = key.get("time").getAsDouble();
                ClipBaker.Interp interp = ClipBaker.interp(key.has("interpolation") ? key.get("interpolation").getAsString() : "linear");
                if ("rotation".equals(channel)) {
                    tracks.rot.frames.put(time, new ClipBaker.Frame(
                            Math.toRadians(num(data, "x")),
                            Math.toRadians(num(data, "y")),
                            Math.toRadians(num(data, "z")),
                            interp
                    ));
                } else if ("position".equals(channel)) {
                    tracks.pos.frames.put(time, new ClipBaker.Frame(
                            num(data, "x") * 0.0625D,
                            num(data, "y") * 0.0625D,
                            -num(data, "z") * 0.0625D,
                            interp
                    ));
                } else if ("scale".equals(channel)) {
                    tracks.scale.frames.put(time, new ClipBaker.Frame(num(data, "x"), num(data, "y"), num(data, "z"), interp));
                }
            }
        }
        return raw;
    }

    private static double num(JsonObject data, String key) {
        if (!data.has(key)) {
            return 0.0D;
        }
        JsonElement el = data.get(key);
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return el.getAsDouble();
        }
        String raw = el.getAsString();
        if (raw == null || raw.isBlank()) {
            return 0.0D;
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return 0.0D;
        }
    }

    private static JsonObject convertV5(JsonObject v5) {
        JsonObject v4 = v5.deepCopy();
        Map<String, JsonObject> groups = new java.util.HashMap<>();
        for (JsonElement element : v5.getAsJsonArray("groups")) {
            JsonObject group = element.getAsJsonObject();
            if (group.has("uuid")) {
                groups.put(group.get("uuid").getAsString(), group);
            }
        }
        JsonArray outliner = new JsonArray();
        if (v5.has("outliner")) {
            for (JsonElement element : v5.getAsJsonArray("outliner")) {
                JsonObject converted = convertChild(element, groups);
                if (converted != null) {
                    outliner.add(converted);
                }
            }
        }
        v4.add("outliner", outliner);
        v4.remove("groups");
        return v4;
    }

    private static @Nullable JsonObject convertNode(JsonObject node, Map<String, JsonObject> groups) {
        if (!node.has("uuid")) {
            return null;
        }
        JsonObject group = groups.get(node.get("uuid").getAsString());
        if (group == null) {
            return null;
        }
        JsonObject v4 = new JsonObject();
        v4.addProperty("name", group.get("name").getAsString());
        if (group.has("origin")) {
            v4.add("origin", group.get("origin").deepCopy());
        }
        if (group.has("rotation")) {
            v4.add("rotation", group.get("rotation").deepCopy());
        }
        JsonArray children = new JsonArray();
        if (node.has("children") && node.get("children").isJsonArray()) {
            for (JsonElement child : node.getAsJsonArray("children")) {
                JsonObject converted = convertChild(child, groups);
                if (converted != null) {
                    children.add(converted);
                }
            }
        }
        v4.add("children", children);
        return v4;
    }

    private static @Nullable JsonObject convertChild(JsonElement child, Map<String, JsonObject> groups) {
        if (child.isJsonObject()) {
            return convertNode(child.getAsJsonObject(), groups);
        }
        if (child.isJsonPrimitive()) {
            String uuid = child.getAsString();
            if (!groups.containsKey(uuid)) {
                return null;
            }
            JsonObject wrapper = new JsonObject();
            wrapper.addProperty("uuid", uuid);
            return convertNode(wrapper, groups);
        }
        return null;
    }
}
