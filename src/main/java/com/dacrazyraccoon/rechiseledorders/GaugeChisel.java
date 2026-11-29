package com.dacrazyraccoon.rechiseledorders;

import java.util.ArrayList;
import java.util.List;

import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts.CraftingEntry;
import com.supermartijn642.rechiseled.api.chiseling.ChiselingRecipeManager;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Factory Gauge support (Mechanical Chisel and Mechanical Saw). A gauge whose item is a chiseled variant of its only input ("keep 64 barky black
 * wool, made from black wool") sends its inputs to the recipe address. Create attaches recipe info only for
 * crafting-table arrangements, so without this the chisel would get plain wool and chisel it randomly. Here
 * the gauge's request gets the matching chisel job: input -> the gauge's item, for the requested amount.
 *
 * <p>Left alone: gauges with a crafting arrangement (Mechanical Crafters), gauges with several inputs, and
 * gauges whose item is not a valid chiseling of the input. Runs on the server, so it works for every player.
 */
public final class GaugeChisel {

    private GaugeChisel() {
    }

    public static PackageOrderWithCrafts withChiselJob(PackageOrderWithCrafts order, ItemStack gaugeItem,
                                                      List<ItemStack> craftingArrangement, Level level) {
        if (order == null || level == null || gaugeItem == null || gaugeItem.isEmpty())
            return order;
        if (craftingArrangement != null && !craftingArrangement.isEmpty())
            return order;
        if (order.orderedCrafts() != null && !order.orderedCrafts().isEmpty())
            return order;
        List<BigItemStack> inputs = new ArrayList<>();
        for (BigItemStack stack : order.stacks())
            if (stack != null && !stack.stack.isEmpty() && stack.count > 0)
                inputs.add(stack);
        if (inputs.size() != 1)
            return order;
        BigItemStack input = inputs.get(0);
        int jobCount;
        if (ChiselRules.isValidTarget(ChiselingRecipeManager.get(level), input.stack.getItem(), gaugeItem.getItem())) {
            jobCount = input.count;
        } else {
            // saw gauge, e.g. "keep 64 copycat steps, made from zinc ingots": one input item per saw craft
            var sawRecipe = SawRules.findRecipe(level, input.stack.getItem(), gaugeItem.getItem());
            if (sawRecipe.isEmpty())
                return order;
            jobCount = input.count;
        }
        List<CraftingEntry> crafts = List.of(ChiselEncoding.encode(new ItemStack(input.stack.getItem()),
                new ItemStack(gaugeItem.getItem()), jobCount));
        return new PackageOrderWithCrafts(order.orderedStacks(), crafts);
    }
}
