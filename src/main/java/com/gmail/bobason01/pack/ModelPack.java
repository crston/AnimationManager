package com.gmail.bobason01.pack;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ModelPack {

    public final String id;
    public final List<BoneDef> bones;
    private final Map<String, BakedClip> clips;
    private final Map<String, String> lowerToName;

    ModelPack(String id, List<BoneDef> bones, Map<String, BakedClip> clips, Map<String, String> lowerToName) {
        this.id = id;
        this.bones = bones;
        this.clips = clips;
        this.lowerToName = lowerToName;
    }

    public @Nullable BakedClip clip(@NotNull String name) {
        BakedClip direct = clips.get(name);
        if (direct != null) {
            return direct;
        }
        String mapped = lowerToName.get(name.toLowerCase(Locale.ROOT));
        return mapped == null ? null : clips.get(mapped);
    }

    public boolean hasClip(@NotNull String name) {
        return clip(name) != null;
    }

    public @Nullable BakedClip defaultClip() {
        BakedClip same = clip(id);
        if (same != null) {
            return same;
        }
        if (clips.size() == 1) {
            return clips.values().iterator().next();
        }
        for (String name : new String[]{"idle", "animation", "default", "stand"}) {
            BakedClip named = clip(name);
            if (named != null) {
                return named;
            }
        }
        return clips.isEmpty() ? null : clips.values().iterator().next();
    }

    public @NotNull Set<String> clipNames() {
        return Collections.unmodifiableSet(clips.keySet());
    }

    public @NotNull String boneTree() {
        StringBuilder sb = new StringBuilder("bones=");
        sb.append(count(bones)).append(" [");
        for (int i = 0; i < bones.size(); i++) {
            if (i > 0) {
                sb.append(" | ");
            }
            appendBone(sb, bones.get(i));
        }
        return sb.append(']').toString();
    }

    private static int count(List<BoneDef> roots) {
        int n = 0;
        for (BoneDef bone : roots) {
            n += 1 + count(bone.children);
        }
        return n;
    }

    private static void appendBone(StringBuilder sb, BoneDef bone) {
        sb.append(bone.name);
        if (bone.limb != null) {
            sb.append(':').append(bone.limb);
        }
        sb.append(String.format(Locale.US, "(%.3f,%.3f,%.3f)", bone.originX, bone.originY, bone.originZ));
        if (!bone.children.isEmpty()) {
            sb.append('{');
            for (int i = 0; i < bone.children.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                appendBone(sb, bone.children.get(i));
            }
            sb.append('}');
        }
    }
}
