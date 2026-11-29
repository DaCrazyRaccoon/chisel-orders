package com.dacrazyraccoon.rechiseledorders.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import com.dacrazyraccoon.rechiseledorders.GaugeChisel;
import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;

import net.minecraft.world.item.ItemStack;

/** Gives a Factory Gauge's request the chisel job when the gauge's item is a chiseled variant of its input. */
@Mixin(value = FactoryPanelBehaviour.class, remap = false)
public abstract class FactoryPanelBehaviourMixin {

    @Shadow
    public List<ItemStack> activeCraftingArrangement;

    @ModifyArg(method = "tickRequests", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/logistics/packagerLink/LogisticsManager;findPackagersForRequest(Ljava/util/UUID;Lcom/simibubi/create/content/logistics/stockTicker/PackageOrderWithCrafts;Lcom/simibubi/create/content/logistics/packager/IdentifiedInventory;Ljava/lang/String;)Lcom/google/common/collect/Multimap;"),
            index = 1)
    private PackageOrderWithCrafts rechiseledorders$gaugeChiselJob(PackageOrderWithCrafts order) {
        FactoryPanelBehaviour self = (FactoryPanelBehaviour) (Object) this;
        return GaugeChisel.withChiselJob(order, self.getFilter(), activeCraftingArrangement, self.getWorld());
    }
}
