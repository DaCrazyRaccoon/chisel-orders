package com.dacrazyraccoon.rechiseledorders;

import net.minecraft.world.item.ItemStack;

/**
 * The package a Packager is currently unwrapping. Create's UnpackingHandler only receives the items and the
 * order context, not the box, but the chisel needs the box's order id to tell orders apart and to ignore a
 * repeated job list. Set by {@code PackagerBlockEntityMixin} around {@code unwrapBox}; server thread only.
 */
public final class UnpackingBox {

    private static final ThreadLocal<ItemStack> CURRENT = new ThreadLocal<>();

    private UnpackingBox() {
    }

    public static void set(ItemStack box) {
        CURRENT.set(box);
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static ItemStack get() {
        ItemStack box = CURRENT.get();
        return box == null ? ItemStack.EMPTY : box;
    }
}
