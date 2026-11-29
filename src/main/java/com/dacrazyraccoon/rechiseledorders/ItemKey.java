package com.dacrazyraccoon.rechiseledorders;

import net.minecraft.world.item.ItemStack;

/** An item stack prototype (count 1) usable as a map/list key: equal when same item and same components. */
public final class ItemKey {

    private final ItemStack stack;
    private final int hash;

    private ItemKey(ItemStack stack) {
        this.stack = stack;
        this.hash = ItemStack.hashItemAndComponents(stack);
    }

    /** The item with its default components only. */
    public static ItemKey plain(net.minecraft.world.item.Item item) {
        return new ItemKey(new ItemStack(item));
    }

    public static ItemKey of(ItemStack stack) {
        return new ItemKey(stack.copyWithCount(1));
    }

    /** A copy of the prototype with the given count. */
    public ItemStack stack(int count) {
        return stack.copyWithCount(count);
    }

    public ItemStack prototype() {
        return stack;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ItemKey other && ItemStack.isSameItemSameComponents(stack, other.stack);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return stack.getItem().toString();
    }
}
