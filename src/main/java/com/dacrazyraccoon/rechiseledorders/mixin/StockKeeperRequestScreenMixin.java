package com.dacrazyraccoon.rechiseledorders.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.dacrazyraccoon.rechiseledorders.client.ChiselOrderClient;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;

/**
 * Create's Stock Keeper only turns crafting-table recipes into order crafts. Right before it builds the
 * request packet, add the chisel jobs for the Mechanical Chiseling recipes that were added with "+".
 */
@Mixin(value = StockKeeperRequestScreen.class, remap = false)
public abstract class StockKeeperRequestScreenMixin {

    @ModifyVariable(method = "sendIt",
            at = @At(value = "NEW", target = "com/simibubi/create/content/logistics/stockTicker/PackageOrderRequestPacket"))
    private PackageOrderWithCrafts rechiseledorders$addChiselJobs(PackageOrderWithCrafts order) {
        return ChiselOrderClient.withChiselJobs(order, ((StockKeeperRequestScreen) (Object) this).recipesToOrder);
    }
}
