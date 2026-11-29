package com.dacrazyraccoon.rechiseledorders;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.api.packager.unpacking.UnpackingHandler;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How a Packager unpacks into a Mechanical Chisel or Mechanical Saw. Packages that belong to a Stock Keeper order (they have
 * order data) go into the chisel's order buffer, where the order's chisel jobs claim them. Everything else is
 * inserted the default way, so plain packages behave exactly as before.
 */
public enum ChiselUnpackingHandler implements UnpackingHandler {
    INSTANCE;

    @Override
    public boolean unpack(Level level, BlockPos pos, BlockState state, Direction side, List<ItemStack> items,
                          @Nullable PackageOrderWithCrafts orderContext, boolean simulate) {
        ItemStack box = UnpackingBox.get();
        BlockEntity be = level.getBlockEntity(pos);
        if (box.isEmpty() || !PackageItem.hasOrderData(box) || !(be instanceof ChiselOrderHolder holder))
            return DEFAULT.unpack(level, pos, state, side, items, orderContext, simulate);

        ChiselOrderState orders = holder.rechiseledorders$orders();
        int orderId = PackageItem.getOrderId(box);
        // the saw only takes over boxes that carry jobs for it (or more boxes of such an order)
        if (holder.rechiseledorders$onlyJobPackages() && !orders.hasValidJobs(level, orderContext)
                && !orders.ledger().ordersWithJobs().contains(orderId))
            return DEFAULT.unpack(level, pos, state, side, items, orderContext, simulate);
        if (!orders.isFreeFor(orderId, holder.rechiseledorders$inventory())
                || !orders.canAccept(items))
            return false; // busy with another order: the packager keeps the box and tries again later
        if (simulate)
            return true;
        orders.receive(level, PackageItem.getOrderId(box), orderContext, items);
        be.setChanged();
        return true;
    }
}
