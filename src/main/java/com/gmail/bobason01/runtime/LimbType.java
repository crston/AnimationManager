package com.gmail.bobason01.runtime;

import java.util.Locale;

/**
 * Player-rig limb ids. Names match Blockbench player-model bone names.
 */
public enum LimbType {
    HEAD,
    HIP,
    CHEST,
    RIGHT_ARM,
    RIGHT_FOREARM,
    LEFT_ARM,
    LEFT_FOREARM,
    RIGHT_LEG,
    RIGHT_FORELEG,
    LEFT_LEG,
    LEFT_FORELEG;

    public static final int COUNT = values().length;
    /** Armor-stand right-hand origin compensation, in blocks. */
    public static final double BASE_X = 0.313D;
    public static final double BASE_Y = -1.3520400014901162D;
    public static final double BASE_Z = 0.0D;

    private static final LimbType[] VALUES = values();

    public static LimbType[] all() {
        return VALUES;
    }

    public static LimbType of(String boneName) {
        if (boneName == null || boneName.isEmpty()) {
            return null;
        }
        try {
            return LimbType.valueOf(boneName.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return switch (boneName.toLowerCase(Locale.ROOT)) {
                case "head" -> HEAD;
                case "hip", "waist", "pelvis" -> HIP;
                case "chest", "body", "torso" -> CHEST;
                case "right_arm", "rightarm", "arm_right" -> RIGHT_ARM;
                case "right_forearm", "rightforearm" -> RIGHT_FOREARM;
                case "left_arm", "leftarm", "arm_left" -> LEFT_ARM;
                case "left_forearm", "leftforearm" -> LEFT_FOREARM;
                case "right_leg", "rightleg", "leg_right" -> RIGHT_LEG;
                case "right_foreleg", "rightforeleg" -> RIGHT_FORELEG;
                case "left_leg", "leftleg", "leg_left" -> LEFT_LEG;
                case "left_foreleg", "leftforeleg" -> LEFT_FORELEG;
                default -> null;
            };
        }
    }
}
