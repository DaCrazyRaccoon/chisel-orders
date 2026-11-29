package com.dacrazyraccoon.rechiseledorders;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.dacrazyraccoon.rechiseledorders.core.JobLedger;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.stockTicker.PackageOrder;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts.CraftingEntry;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * How a chisel job travels inside a Create order. Create's {@link CraftingEntry} only carries an ingredient
 * pattern and a count (the crafter's grid layout decides the result), so a chisel job is written as a
 * two-slot pattern:
 * <pre>
 *   [ input x1 (count 1) , target x1 marked with custom data (count 0) ]  x jobCount
 * </pre>
 * The marker has count 0 so the pattern's real ingredients still add up to exactly the ordered input, and
 * the custom-data mark means it can never match a real item (a Repackager simply ignores the entry).
 */
public final class ChiselEncoding {

    public static final String MARK_KEY = "rechiseledorders:chisel_target";

    private ChiselEncoding() {
    }

    public static ItemStack markTarget(ItemStack target) {
        ItemStack marked = target.copyWithCount(1);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(MARK_KEY, true);
        marked.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return marked;
    }

    public static boolean isMarked(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(MARK_KEY);
    }

    /** The real target item for a marked stack (custom data removed). */
    public static ItemStack unmark(ItemStack marked) {
        ItemStack copy = marked.copyWithCount(1);
        copy.remove(DataComponents.CUSTOM_DATA);
        return copy;
    }

    public static CraftingEntry encode(ItemStack input, ItemStack target, int count) {
        List<BigItemStack> pattern = new ArrayList<>(2);
        pattern.add(new BigItemStack(input.copyWithCount(1), 1));
        pattern.add(new BigItemStack(markTarget(target), 0));
        return new CraftingEntry(new PackageOrder(pattern), count);
    }

    public static Optional<JobLedger.JobSpec<ItemKey>> decode(CraftingEntry entry) {
        if (entry == null || entry.pattern() == null || entry.count() <= 0)
            return Optional.empty();
        List<BigItemStack> stacks = entry.pattern().stacks();
        if (stacks.size() != 2)
            return Optional.empty();
        BigItemStack input = stacks.get(0);
        BigItemStack marker = stacks.get(1);
        if (input.stack.isEmpty() || input.count != 1 || marker.stack.isEmpty() || marker.count != 0
                || !isMarked(marker.stack) || isMarked(input.stack))
            return Optional.empty();
        // Security: the order context comes from the client. Only the ITEM of input and target is used; any
        // components the client attached (names, enchantments, attributes, ...) are dropped, so a job can never
        // produce anything but a plain chiseled block, and only plain items are ever chiseled by a job.
        return Optional.of(new JobLedger.JobSpec<>(ItemKey.plain(input.stack.getItem()), ItemKey.plain(marker.stack.getItem()),
                entry.count()));
    }

    /** All chisel jobs in an order context (other crafting entries are ignored). */
    public static List<JobLedger.JobSpec<ItemKey>> decodeAll(PackageOrderWithCrafts context) {
        List<JobLedger.JobSpec<ItemKey>> out = new ArrayList<>();
        if (context == null || context.orderedCrafts() == null)
            return out;
        for (CraftingEntry entry : context.orderedCrafts())
            decode(entry).ifPresent(out::add);
        return out;
    }

    public static boolean hasChiselJobs(PackageOrderWithCrafts context) {
        return !decodeAll(context).isEmpty();
    }
}
