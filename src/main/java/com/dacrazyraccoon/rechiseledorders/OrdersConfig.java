package com.dacrazyraccoon.rechiseledorders;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Common config (config/rechiseledorders-common.toml). Read on the server where the chisels run. */
public final class OrdersConfig {

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue GRACE_TICKS;
    public static final ModConfigSpec.IntValue BUFFER_CAPACITY;

    /** Test hook: when >= 0, overrides {@link #GRACE_TICKS}. */
    public static volatile int graceOverride = -1;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        GRACE_TICKS = b.comment(
                        "How long (ticks) ordered items wait in a Mechanical Chisel for their order's chisel jobs",
                        "to arrive. Orders that come from several packagers can deliver boxes out of order. After",
                        "this, unclaimed items are chiseled normally (like Rechiseled: Create without this addon).")
                .defineInRange("orderGraceTicks", 600, 0, 20 * 60 * 10);
        BUFFER_CAPACITY = b.comment("Most ordered items one Mechanical Chisel holds while working through its jobs.")
                .defineInRange("bufferCapacity", 64 * 64, 64, 64 * 64 * 8);
        SPEC = b.build();
    }

    private OrdersConfig() {
    }

    public static int graceTicks() {
        if (graceOverride >= 0)
            return graceOverride;
        try {
            return GRACE_TICKS.get();
        } catch (IllegalStateException notLoaded) {
            return GRACE_TICKS.getDefault();
        }
    }

    public static int bufferCapacity() {
        try {
            return BUFFER_CAPACITY.get();
        } catch (IllegalStateException notLoaded) {
            return BUFFER_CAPACITY.getDefault();
        }
    }
}
