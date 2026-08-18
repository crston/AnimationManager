package com.gmail.bobason01.skin;

import com.gmail.bobason01.runtime.LimbType;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.Map;

public final class PixelSkinGenerator {

    private static final int ALPHA_FLAG = 25;

    private PixelSkinGenerator() {
    }

    public static Map<LimbType, PixelSkinData> generate(BufferedImage skin, boolean slim, String namespace) {
        BufferedImage image = normalize(skin);
        EnumMap<LimbType, PixelSkinData> data = new EnumMap<>(LimbType.class);
        for (LimbType type : LimbType.all()) {
            String partName = PixelPartSpec.partName(type, slim);
            PixelPartSpec.PartDef part = PixelPartSpec.part(partName);
            if (part == null) {
                continue;
            }
            data.put(type, generatePart(image, part, namespace));
        }
        return data;
    }

    private static PixelSkinData generatePart(BufferedImage image, PixelPartSpec.PartDef part, String namespace) {
        int total = part.totalPixels();
        int[] colors = new int[total * 2];
        boolean[] flags = new boolean[total];
        int index = 0;
        for (PixelPartSpec.PixelFace face : PixelPartSpec.FACE_ORDER) {
            int[] region = part.regions().get(face);
            if (region == null) {
                continue;
            }
            int cols = part.cols(face);
            int rows = part.rows(face);
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    int cc = part.readCol(face, c);
                    int rr = part.readRow(face, r);
                    int base = pixel(image, region[0] + cc, region[1] + rr);
                    int overlay = pixel(image, region[0] + part.overlayDx() + cc, region[1] + part.overlayDy() + rr);
                    if ((base >>> 24) == 0 && (overlay >>> 24) != 0) {
                        base = overlay;
                    }
                    colors[index] = rgb(base);
                    colors[total + index] = rgb(overlay);
                    flags[index] = (overlay >>> 24) >= ALPHA_FLAG;
                    index++;
                }
            }
        }
        return new PixelSkinData(namespace + ":" + part.name(), colors, flags);
    }

    private static int pixel(BufferedImage image, int x, int y) {
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) {
            return 0;
        }
        return image.getRGB(x, y);
    }

    private static int rgb(int argb) {
        return (argb >>> 24) == 0 ? 0 : argb & 0xFFFFFF;
    }

    static BufferedImage normalize(BufferedImage skin) {
        BufferedImage image = skin;
        if (image.getWidth() != 64) {
            int height = Math.max(1, image.getHeight() * 64 / image.getWidth());
            image = scaleNearest(image, 64, height);
        }
        if (image.getHeight() == 32) {
            return convertLegacy(image);
        }
        if (image.getHeight() != 64) {
            image = scaleNearest(image, 64, 64);
        }
        return image;
    }

    private static BufferedImage scaleNearest(BufferedImage source, int width, int height) {
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                scaled.setRGB(x, y, source.getRGB(x * source.getWidth() / width, y * source.getHeight() / height));
            }
        }
        return scaled;
    }

    private static BufferedImage convertLegacy(BufferedImage legacy) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.drawImage(legacy, 0, 0, null);
        graphics.dispose();
        mirrorLimb(image, 0, 16, 16, 48, 4, 12, 4);
        mirrorLimb(image, 40, 16, 32, 48, 4, 12, 4);
        return image;
    }

    private static void mirrorLimb(BufferedImage image, int srcX, int srcY, int dstX, int dstY, int w, int h, int d) {
        copyMirrored(image, srcX + d, srcY, dstX + d, dstY, w, d);
        copyMirrored(image, srcX + d + w, srcY, dstX + d + w, dstY, w, d);
        copyMirrored(image, srcX + d + w, srcY + d, dstX, dstY + d, d, h);
        copyMirrored(image, srcX + d, srcY + d, dstX + d, dstY + d, w, h);
        copyMirrored(image, srcX, srcY + d, dstX + d + w, dstY + d, d, h);
        copyMirrored(image, srcX + 2 * d + w, srcY + d, dstX + 2 * d + w, dstY + d, w, h);
    }

    private static void copyMirrored(BufferedImage image, int srcX, int srcY, int dstX, int dstY, int w, int h) {
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                image.setRGB(dstX + (w - 1 - x), dstY + y, image.getRGB(srcX + x, srcY + y));
            }
        }
    }
}
