package com.dacrazyraccoon.rechiseledorders;

import java.util.List;

import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.processing.recipe.ProcessingInventory;
import com.simibubi.create.foundation.item.ItemHelper;
import com.supermartijn642.rechiseled.create.mechanical_chisel.MechanicalChiselBlockEntity;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The Mechanical Chisel's own inventory, plus: a Create package put into it (from a belt, funnel, chute, a
 * Repackager line or dropped on top) is opened like a Mechanical Crafter would. Its contents go to the
 * chisel's order buffer under the package's order, and the chisel then works through them one block at a
 * time. Everything that is not a package behaves exactly like before.
 */
public class PackageOpeningInventory extends ProcessingInventory {

    private final MechanicalChiselBlockEntity chisel;

    public PackageOpeningInventory(MechanicalChiselBlockEntity chisel, boolean slotLimit) {
        super(chisel::start);
        this.chisel = chisel;
        withSlotLimit(slotLimit);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (slot != 0 || !PackageItem.isPackage(stack))
            return super.insertItem(slot, stack, simulate);
        Level level = chisel.getLevel();
        if (level == null || level.isClientSide || !(chisel instanceof ChiselOrderHolder holder))
            return stack;
        List<ItemStack> contents = ItemHelper.getNonEmptyStacks(PackageItem.getContents(stack));
        ChiselOrderState orders = holder.rechiseledorders$orders();
        int orderId = PackageItem.hasOrderData(stack) ? PackageItem.getOrderId(stack) : ChiselOrderState.NO_ORDER;
        if (!orders.isFreeFor(orderId, this) || (!contents.isEmpty() && !orders.canAccept(contents)))
            return stack; // busy with another order: the package waits on the belt / in the chute
        if (!simulate) {
            if (PackageItem.hasOrderData(stack))
                orders.receive(level, PackageItem.getOrderId(stack), PackageItem.getOrderContext(stack), contents);
            else
                orders.receivePlain(level, contents);
            chisel.setChanged();
        }
        return stack.copyWithCount(stack.getCount() - 1); // one package at a time; the box itself is used up
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return PackageItem.isPackage(stack) ? slot == 0 : super.isItemValid(slot, stack);
    }
}
