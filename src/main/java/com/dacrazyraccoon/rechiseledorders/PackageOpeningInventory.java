package com.dacrazyraccoon.rechiseledorders;

import java.util.List;
import java.util.function.Consumer;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.processing.recipe.ProcessingInventory;
import com.simibubi.create.foundation.item.ItemHelper;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The machine's own inventory (Mechanical Chisel or Mechanical Saw), plus: a Create package put into it (from a
 * belt, funnel, chute, a Repackager line or dropped on top) is opened like a Mechanical Crafter would. Its
 * contents go to the machine's order buffer under the package's order, and the machine then works through them
 * one item at a time. Everything that is not a package behaves exactly like before.
 *
 * <p>The saw only takes packages that carry jobs for it; other packages go to the saw's own handling (it opens
 * them and passes the contents through), as in plain Create.
 */
public class PackageOpeningInventory extends ProcessingInventory {

    private final KineticBlockEntity machine;

    public PackageOpeningInventory(KineticBlockEntity machine, Consumer<ItemStack> start, boolean slotLimit) {
        super(start);
        this.machine = machine;
        withSlotLimit(slotLimit);
    }

    private boolean takesOver(ChiselOrderHolder holder, Level level, ItemStack box) {
        if (!holder.rechiseledorders$onlyJobPackages())
            return true;
        if (!PackageItem.hasOrderData(box))
            return false;
        ChiselOrderState orders = holder.rechiseledorders$orders();
        return orders.hasValidJobs(level, PackageItem.getOrderContext(box))
                || orders.ledger().ordersWithJobs().contains(PackageItem.getOrderId(box));
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (slot != 0 || !PackageItem.isPackage(stack))
            return super.insertItem(slot, stack, simulate);
        Level level = machine.getLevel();
        if (level == null || level.isClientSide || !(machine instanceof ChiselOrderHolder holder))
            return super.insertItem(slot, stack, simulate);
        if (!takesOver(holder, level, stack))
            return super.insertItem(slot, stack, simulate);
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
            machine.setChanged();
        }
        return stack.copyWithCount(stack.getCount() - 1); // one package at a time; the box itself is used up
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return PackageItem.isPackage(stack) ? slot == 0 : super.isItemValid(slot, stack);
    }
}
