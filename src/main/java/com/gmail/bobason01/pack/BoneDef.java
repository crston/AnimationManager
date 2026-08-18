package com.gmail.bobason01.pack;

import com.gmail.bobason01.runtime.LimbType;

import java.util.ArrayList;
import java.util.List;

public final class BoneDef {

    public final String name;
    public final double originX;
    public final double originY;
    public final double originZ;
    public final double rotX;
    public final double rotY;
    public final double rotZ;
    public final LimbType limb;
    public final List<BoneDef> children = new ArrayList<>(4);

    public BoneDef(
            String name,
            double originX,
            double originY,
            double originZ,
            double rotX,
            double rotY,
            double rotZ,
            LimbType limb
    ) {
        this.name = name;
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.rotX = rotX;
        this.rotY = rotY;
        this.rotZ = rotZ;
        this.limb = limb;
    }
}
