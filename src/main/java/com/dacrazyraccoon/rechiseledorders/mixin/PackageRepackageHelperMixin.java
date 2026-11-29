package com.dacrazyraccoon.rechiseledorders.mixin;

import java.util.ArrayList;
import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.dacrazyraccoon.rechiseledorders.ChiselEncoding;
import com.dacrazyraccoon.rechiseledorders.ItemKey;
import com.dacrazyraccoon.rechiseledorders.core.JobLedger;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.packager.repackager.PackageRepackageHelper;
import com.simibubi.create.content.logistics.stockTicker.PackageOrder;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts.CraftingEntry;

import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Repackager support for chisel orders, the same way it splits crafting orders for Mechanical Crafters: one
 * package per chisel recipe. A box holds only the source blocks of ONE job ("3 black wool -> barky black
 * wool") and carries a job list with only that job, under its own order id. A job too big for one box is split
 * over several boxes, each with its share of the job.
 *
 * <p>Create's own split would build a box from the job's pattern instead (a free source block plus a free
 * marker item), so chisel jobs never reach it. Items of the order that no job uses are repacked normally and
 * their box gets the order's job list WITHOUT chisel jobs, so they leave the chisel unchanged.
 */
@Mixin(value = PackageRepackageHelper.class, remap = false)
public abstract class PackageRepackageHelperMixin {

    @Shadow
    protected abstract List<BigItemStack> repackBasedOnRecipes(InventorySummary summary, PackageOrderWithCrafts order,
                                                               String address, RandomSource r);

    @Inject(method = "repackBasedOnRecipes", at = @At("HEAD"), cancellable = true)
    private void rechiseledorders$onePackagePerChiselJob(InventorySummary summary, PackageOrderWithCrafts order,
                                                         String address, RandomSource r,
                                                         CallbackInfoReturnable<List<BigItemStack>> cir) {
        if (order == null || order.orderedCrafts() == null || order.orderedCrafts().isEmpty())
            return;
        List<CraftingEntry> otherCrafts = new ArrayList<>();
        List<BigItemStack> boxes = new ArrayList<>();
        boolean anyChisel = false;
        for (CraftingEntry entry : order.orderedCrafts()) {
            var job = ChiselEncoding.decode(entry);
            if (job.isEmpty()) {
                otherCrafts.add(entry);
                continue;
            }
            anyChisel = true;
            boxes.addAll(rechiseledorders$boxesFor(job.get(), summary, r));
        }
        if (!anyChisel)
            return; // plain crafting order: Create's own logic
        if (!otherCrafts.isEmpty())
            boxes.addAll(repackBasedOnRecipes(summary, new PackageOrderWithCrafts(order.orderedStacks(), otherCrafts), address, r));
        cir.setReturnValue(boxes);
    }

    private static List<BigItemStack> rechiseledorders$boxesFor(JobLedger.JobSpec<ItemKey> job, InventorySummary summary,
                                                                RandomSource r) {
        List<BigItemStack> boxes = new ArrayList<>();
        ItemStack input = job.input().prototype();
        int maxStack = Math.max(1, input.getMaxStackSize());
        int left = Math.min(job.count(), summary.getCountOf(input));
        while (left > 0) {
            int inBox = Math.min(left, maxStack * PackageItem.SLOTS);
            ItemStackHandler contents = new ItemStackHandler(PackageItem.SLOTS);
            int toPlace = inBox;
            for (int slot = 0; slot < PackageItem.SLOTS && toPlace > 0; slot++) {
                int n = Math.min(maxStack, toPlace);
                contents.setStackInSlot(slot, input.copyWithCount(n));
                toPlace -= n;
            }
            ItemStack box = PackageItem.containing(contents);
            PackageOrderWithCrafts context = new PackageOrderWithCrafts(
                    new PackageOrder(List.of(new BigItemStack(input.copyWithCount(1), inBox))),
                    List.of(ChiselEncoding.encode(input, job.target().prototype(), inBox)));
            PackageItem.setOrder(box, r.nextInt(), 0, true, 0, true, context);
            boxes.add(new BigItemStack(box, 1));
            summary.add(input, -inBox);
            left -= inBox;
        }
        return boxes;
    }

    /**
     * The order's normal (leftover) boxes must not carry the chisel jobs (their items went in the per-job
     * boxes). They get a "pass unchanged" sentinel job instead (input = target, never run), so the chisel knows
     * it is a chisel order and lets these extra items through untouched.
     */
    @ModifyArg(method = "repack", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/logistics/box/PackageItem;setOrder(Lnet/minecraft/world/item/ItemStack;IIZIZLcom/simibubi/create/content/logistics/stockTicker/PackageOrderWithCrafts;)V"),
            index = 6)
    private PackageOrderWithCrafts rechiseledorders$leftoversWithoutChiselJobs(PackageOrderWithCrafts context) {
        if (context == null || context.orderedCrafts() == null)
            return context;
        List<CraftingEntry> crafts = new ArrayList<>();
        ItemStack sentinel = null;
        for (CraftingEntry entry : context.orderedCrafts()) {
            var job = ChiselEncoding.decode(entry);
            if (job.isEmpty())
                crafts.add(entry);
            else if (sentinel == null)
                sentinel = job.get().input().prototype();
        }
        if (sentinel == null)
            return context;
        crafts.add(ChiselEncoding.encode(sentinel, sentinel, 1));
        return new PackageOrderWithCrafts(context.orderedStacks(), crafts);
    }
}
