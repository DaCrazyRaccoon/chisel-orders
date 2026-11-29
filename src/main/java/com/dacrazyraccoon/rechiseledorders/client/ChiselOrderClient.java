package com.dacrazyraccoon.rechiseledorders.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.dacrazyraccoon.rechiseledorders.ChiselEncoding;
import com.dacrazyraccoon.rechiseledorders.ItemKey;
import com.dacrazyraccoon.rechiseledorders.core.JobLedger;
import com.dacrazyraccoon.rechiseledorders.core.OrderPlanner;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.stockTicker.CraftableBigItemStack;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts.CraftingEntry;

/** Client side of a chisel order: adds the chisel jobs to the order the Stock Keeper is about to send. */
public final class ChiselOrderClient {

    /** Last order the Stock Keeper sent with chisel jobs (read by the automated client test). */
    @Nullable public static volatile PackageOrderWithCrafts lastChiselOrder;

    private ChiselOrderClient() {
    }

    private static boolean isSawRecipe(net.minecraft.world.item.crafting.Recipe<?> recipe) {
        net.minecraft.world.item.crafting.RecipeType<?> type = recipe.getType();
        return type == net.minecraft.world.item.crafting.RecipeType.STONECUTTING
                || type == com.simibubi.create.AllRecipeTypes.CUTTING.getType();
    }

    private static int sawResultCount(net.minecraft.world.item.crafting.Recipe<?> recipe, net.minecraft.world.item.ItemStack fallback) {
        net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
        if (level == null)
            return fallback.getCount();
        net.minecraft.world.item.ItemStack result = recipe.getResultItem(level.registryAccess());
        return result.isEmpty() ? 1 : result.getCount();
    }

    public static PackageOrderWithCrafts withChiselJobs(PackageOrderWithCrafts order, List<CraftableBigItemStack> recipesToOrder) {
        if (order == null || recipesToOrder == null || recipesToOrder.isEmpty())
            return order;

        List<OrderPlanner.Want<ItemKey>> wanted = new ArrayList<>();
        for (CraftableBigItemStack cbis : recipesToOrder) {
            if (cbis.recipe instanceof ChiselOrderRecipe recipe && cbis.count > 0) {
                List<ItemKey> inputs = new ArrayList<>();
                for (net.minecraft.world.item.Item input : recipe.inputs())
                    inputs.add(ItemKey.of(new net.minecraft.world.item.ItemStack(input)));
                wanted.add(new OrderPlanner.Want<>(inputs, ItemKey.of(new net.minecraft.world.item.ItemStack(recipe.target())), cbis.count));
            } else if (cbis.recipe != null && cbis.count > 0 && isSawRecipe(cbis.recipe)) {
                // Stonecutting / Create sawing: one input item per craft, the job count is the number of crafts
                net.minecraft.world.item.ItemStack result = cbis.stack;
                int perCraft = Math.max(1, sawResultCount(cbis.recipe, result));
                int crafts = cbis.count / perCraft;
                if (crafts <= 0 || cbis.recipe.getIngredients().isEmpty())
                    continue;
                List<ItemKey> inputs = new ArrayList<>();
                for (net.minecraft.world.item.ItemStack option : cbis.recipe.getIngredients().get(0).getItems())
                    if (!option.isEmpty() && !inputs.contains(ItemKey.plain(option.getItem())))
                        inputs.add(ItemKey.plain(option.getItem()));
                if (!inputs.isEmpty())
                    wanted.add(new OrderPlanner.Want<>(inputs, ItemKey.plain(result.getItem()), crafts));
            }
        }
        if (wanted.isEmpty())
            return order;

        Map<ItemKey, Integer> ordered = new LinkedHashMap<>();
        for (BigItemStack stack : order.stacks())
            if (!stack.stack.isEmpty() && stack.count > 0)
                ordered.merge(ItemKey.plain(stack.stack.getItem()), stack.count, Integer::sum);

        List<JobLedger.JobSpec<ItemKey>> jobs = OrderPlanner.allocate(ordered, wanted);
        if (jobs.isEmpty())
            return order;

        List<CraftingEntry> crafts = new ArrayList<>(order.orderedCrafts());
        for (JobLedger.JobSpec<ItemKey> job : jobs)
            crafts.add(ChiselEncoding.encode(job.input().prototype(), job.target().prototype(), job.count()));
        PackageOrderWithCrafts result = new PackageOrderWithCrafts(order.orderedStacks(), crafts);
        lastChiselOrder = result;
        return result;
    }
}
