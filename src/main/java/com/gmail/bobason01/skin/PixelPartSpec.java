package com.gmail.bobason01.skin;

import com.gmail.bobason01.runtime.LimbType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PixelPartSpec {

    public static final PixelFace[] FACE_ORDER = {
            PixelFace.FRONT, PixelFace.BACK, PixelFace.RIGHT, PixelFace.LEFT, PixelFace.TOP, PixelFace.BOTTOM
    };
    private static final Map<String, PartDef> PARTS = new LinkedHashMap<>();

    static {
        register("head", 8, 8, 8, regions(8, 8, 24, 8, 0, 8, 16, 8, 8, 0, 16, 0), 32, 0);
        registerSplit("chest", "hip", 8, 12, 4, regions(20, 20, 32, 20, 16, 20, 28, 20, 20, 16, 28, 16), 0, 16, 8);
        registerSplit("arm_right_upper", "arm_right_lower", 4, 12, 4, regions(44, 20, 52, 20, 40, 20, 48, 20, 44, 16, 48, 16), 0, 16, 6);
        registerSplit("arm_left_upper", "arm_left_lower", 4, 12, 4, regions(36, 52, 44, 52, 32, 52, 40, 52, 36, 48, 40, 48), 16, 0, 6);
        registerSplit("arm_right_upper_slim", "arm_right_lower_slim", 3, 12, 4, regions(44, 20, 51, 20, 40, 20, 47, 20, 44, 16, 47, 16), 0, 16, 6);
        registerSplit("arm_left_upper_slim", "arm_left_lower_slim", 3, 12, 4, regions(36, 52, 43, 52, 32, 52, 39, 52, 36, 48, 39, 48), 16, 0, 6);
        registerSplit("leg_right_upper", "leg_right_lower", 4, 12, 4, regions(4, 20, 12, 20, 0, 20, 8, 20, 4, 16, 8, 16), 0, 16, 6);
        registerSplit("leg_left_upper", "leg_left_lower", 4, 12, 4, regions(20, 52, 28, 52, 16, 52, 24, 52, 20, 48, 24, 48), -16, 0, 6);
    }

    private PixelPartSpec() {
    }

    public static Map<String, PartDef> parts() {
        return Collections.unmodifiableMap(PARTS);
    }

    public static PartDef part(String name) {
        return PARTS.get(name);
    }

    public static String partName(LimbType type, boolean slim) {
        String base = switch (type) {
            case HEAD -> "head";
            case CHEST -> "chest";
            case HIP -> "hip";
            case RIGHT_ARM -> "arm_right_upper";
            case RIGHT_FOREARM -> "arm_right_lower";
            case LEFT_ARM -> "arm_left_upper";
            case LEFT_FOREARM -> "arm_left_lower";
            case RIGHT_LEG -> "leg_right_upper";
            case RIGHT_FORELEG -> "leg_right_lower";
            case LEFT_LEG -> "leg_left_upper";
            case LEFT_FORELEG -> "leg_left_lower";
        };
        if (slim && base.startsWith("arm_")) {
            return base + "_slim";
        }
        return base;
    }

    private static Map<PixelFace, int[]> regions(int... xy) {
        LinkedHashMap<PixelFace, int[]> map = new LinkedHashMap<>();
        for (int i = 0; i < FACE_ORDER.length; i++) {
            map.put(FACE_ORDER[i], new int[]{xy[i * 2], xy[i * 2 + 1]});
        }
        return map;
    }

    private static void register(String name, int w, int h, int d, Map<PixelFace, int[]> regions, int overlayDx, int overlayDy) {
        PARTS.put(name, new PartDef(name, w, h, d, regions, overlayDx, overlayDy));
    }

    private static void registerSplit(
            String upperName, String lowerName, int w, int h, int d,
            Map<PixelFace, int[]> regions, int overlayDx, int overlayDy, int splitRow
    ) {
        LinkedHashMap<PixelFace, int[]> upper = new LinkedHashMap<>();
        LinkedHashMap<PixelFace, int[]> lower = new LinkedHashMap<>();
        for (PixelFace face : new PixelFace[]{PixelFace.FRONT, PixelFace.BACK, PixelFace.RIGHT, PixelFace.LEFT}) {
            int[] region = regions.get(face);
            upper.put(face, region);
            lower.put(face, new int[]{region[0], region[1] + splitRow});
        }
        upper.put(PixelFace.TOP, regions.get(PixelFace.TOP));
        upper.put(PixelFace.BOTTOM, null);
        lower.put(PixelFace.TOP, null);
        lower.put(PixelFace.BOTTOM, regions.get(PixelFace.BOTTOM));
        PARTS.put(upperName, new PartDef(upperName, w, splitRow, d, upper, overlayDx, overlayDy));
        PARTS.put(lowerName, new PartDef(lowerName, w, h - splitRow, d, lower, overlayDx, overlayDy));
    }

    public enum PixelFace {
        FRONT("south", false, false),
        BACK("north", false, false),
        RIGHT("west", true, false),
        LEFT("east", true, false),
        TOP("up", false, false),
        BOTTOM("down", true, true);

        private final String outward;
        private final boolean flipH;
        private final boolean flipV;

        PixelFace(String outward, boolean flipH, boolean flipV) {
            this.outward = outward;
            this.flipH = flipH;
            this.flipV = flipV;
        }

        public String outward() {
            return outward;
        }

        public boolean flipH() {
            return flipH;
        }

        public boolean flipV() {
            return flipV;
        }
    }

    public static final class PartDef {
        private final String name;
        private final int width;
        private final int height;
        private final int depth;
        private final Map<PixelFace, int[]> regions;
        private final int overlayDx;
        private final int overlayDy;

        PartDef(String name, int width, int height, int depth, Map<PixelFace, int[]> regions, int overlayDx, int overlayDy) {
            this.name = name;
            this.width = width;
            this.height = height;
            this.depth = depth;
            this.regions = Collections.unmodifiableMap(regions);
            this.overlayDx = overlayDx;
            this.overlayDy = overlayDy;
        }

        public String name() {
            return name;
        }

        public int width() {
            return width;
        }

        public int height() {
            return height;
        }

        public int depth() {
            return depth;
        }

        public Map<PixelFace, int[]> regions() {
            return regions;
        }

        public int overlayDx() {
            return overlayDx;
        }

        public int overlayDy() {
            return overlayDy;
        }

        public int cols(PixelFace face) {
            return face == PixelFace.RIGHT || face == PixelFace.LEFT ? depth : width;
        }

        public int rows(PixelFace face) {
            return face == PixelFace.TOP || face == PixelFace.BOTTOM ? depth : height;
        }

        public int totalPixels() {
            int total = 0;
            for (PixelFace face : FACE_ORDER) {
                if (regions.get(face) == null) {
                    continue;
                }
                total += cols(face) * rows(face);
            }
            return total;
        }

        public int readCol(PixelFace face, int col) {
            return face.flipH() ? cols(face) - 1 - col : col;
        }

        public int readRow(PixelFace face, int row) {
            return face.flipV() ? rows(face) - 1 - row : row;
        }

        public List<PixelCube> cubes(boolean overlay) {
            double x0 = (16 - width) / 2.0D;
            double y0 = 8.0D - height;
            double z0 = (16 - depth) / 2.0D;
            double ux = 1.0D, uy = 1.0D, uz = 1.0D;
            if (overlay) {
                ux = (width + 1.0D) / width;
                uy = (height + 1.0D) / height;
                uz = (depth + 1.0D) / depth;
                x0 -= 0.5D;
                y0 -= 0.5D;
                z0 -= 0.5D;
            }
            ArrayList<PixelCube> cubes = new ArrayList<>(totalPixels());
            int index = 0;
            for (PixelFace face : FACE_ORDER) {
                if (regions.get(face) == null) {
                    continue;
                }
                int cols = cols(face);
                int rows = rows(face);
                for (int r = 0; r < rows; r++) {
                    for (int c = 0; c < cols; c++) {
                        cubes.add(cube(index++, face, r, c, x0, y0, z0, ux, uy, uz));
                    }
                }
            }
            return cubes;
        }

        private PixelCube cube(int index, PixelFace face, int r, int c, double x0, double y0, double z0, double ux, double uy, double uz) {
            double x1 = x0 + width * ux;
            double y1 = y0 + height * uy;
            double z1 = z0 + depth * uz;
            return switch (face) {
                case FRONT -> {
                    double x = x0 + c * ux;
                    double y = y1 - (r + 1) * uy;
                    yield new PixelCube(index, face, r, c, new double[]{x, y, z1 - uz}, new double[]{x + ux, y + uy, z1});
                }
                case BACK -> {
                    double x = x1 - (c + 1) * ux;
                    double y = y1 - (r + 1) * uy;
                    yield new PixelCube(index, face, r, c, new double[]{x, y, z0}, new double[]{x + ux, y + uy, z0 + uz});
                }
                case RIGHT -> {
                    double z = z1 - (c + 1) * uz;
                    double y = y1 - (r + 1) * uy;
                    yield new PixelCube(index, face, r, c, new double[]{x0, y, z}, new double[]{x0 + ux, y + uy, z + uz});
                }
                case LEFT -> {
                    double z = z0 + c * uz;
                    double y = y1 - (r + 1) * uy;
                    yield new PixelCube(index, face, r, c, new double[]{x1 - ux, y, z}, new double[]{x1, y + uy, z + uz});
                }
                case TOP -> {
                    double x = x0 + c * ux;
                    double z = z0 + r * uz;
                    yield new PixelCube(index, face, r, c, new double[]{x, y1 - uy, z}, new double[]{x + ux, y1, z + uz});
                }
                case BOTTOM -> {
                    double x = x0 + c * ux;
                    double z = z1 - (r + 1) * uz;
                    yield new PixelCube(index, face, r, c, new double[]{x, y0, z}, new double[]{x + ux, y0 + uy, z + uz});
                }
            };
        }
    }

    public static final class PixelCube {
        public final int index;
        public final PixelFace face;
        public final int row;
        public final int col;
        public final double[] from;
        public final double[] to;

        PixelCube(int index, PixelFace face, int row, int col, double[] from, double[] to) {
            this.index = index;
            this.face = face;
            this.row = row;
            this.col = col;
            this.from = from;
            this.to = to;
        }
    }
}
