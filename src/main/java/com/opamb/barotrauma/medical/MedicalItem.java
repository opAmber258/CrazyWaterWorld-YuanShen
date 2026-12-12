package com.opamb.barotrauma.medical;

import com.opamb.barotrauma.medical.affliction.TreatmentSpec;
import net.minecraft.world.item.Item;

/**
 * 医疗物品及其治疗规格。用药由服务端 MedicalTreatPacket 处理。
 */
public class MedicalItem extends Item {

    private final TreatmentSpec spec;

    public MedicalItem(Properties properties, TreatmentSpec spec) {
        super(properties);
        this.spec = spec;
    }

    public TreatmentSpec spec() {
        return spec;
    }
}
