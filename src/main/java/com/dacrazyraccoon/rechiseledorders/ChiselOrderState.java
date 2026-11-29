package com.dacrazyraccoon.rechiseledorders;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.dacrazyraccoon.rechiseledorders.core.JobLedger;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;
import com.simibubi.create.content.processing.recipe.ProcessingInventory;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Order state attached (by mixin) to every Mechanical Chisel and Mechanical Saw block entity. Server side only.
 * The machine decides which jobs are valid (Rechiseled rules for the chisel, saw recipes for the saw).
 */
public final class ChiselOrderState {

    /** "Can this machine turn {@code input} into {@code target}?" */
    @FunctionalInterface
    public interface JobValidator {
        boolean isValid(Level level, net.minecraft.world.item.Item input, net.minecraft.world.item.Item target);
    }

    /** Chisel rules (Rechiseled chiseling recipes). */
    public static final JobValidator CHISEL = (level, input, target) ->
            ChiselRules.isValidTarget(com.supermartijn642.rechiseled.api.chiseling.ChiselingRecipeManager.get(level), input, target);

    private final JobValidator validator;

    public ChiselOrderState() {
        this(CHISEL);
    }

    public ChiselOrderState(JobValidator validator) {
        this.validator = validator;
    }

    /** True when the order context asks for at least one job this machine can do. */
    public boolean hasValidJobs(Level level, @Nullable PackageOrderWithCrafts context) {
        if (context == null || level == null)
            return false;
        for (JobLedger.JobSpec<ItemKey> spec : ChiselEncoding.decodeAll(context))
            if (!spec.input().equals(spec.target())
                    && validator.isValid(level, spec.input().prototype().getItem(), spec.target().prototype().getItem()))
                return true;
        return false;
    }

    @Nullable
    public ItemKey currentInput() {
        return currentInput;
    }

    private final JobLedger<ItemKey> ledger = new JobLedger<>();
    /** The job item currently inside the chisel, and what it must become. */
    @Nullable private ItemKey currentInput;
    @Nullable private ItemKey currentTarget;

    public JobLedger<ItemKey> ledger() {
        return ledger;
    }

    @Nullable
    public ItemKey currentTarget() {
        return currentTarget;
    }

    // ------------------------------------------------------------------ receiving packages

    /** Order id used for packages without order data. */
    public static final int NO_ORDER = Integer.MIN_VALUE;

    /**
     * One order at a time: a new package is only taken when the chisel is idle (nothing waiting, nothing in
     * the chisel). The one exception is another box of the order it is already working on (an order can arrive
     * in several boxes). Refused packages stay where they are (belt, chute, funnel, packager, frogport).
     */
    public boolean isFreeFor(int orderId, ProcessingInventory inventory) {
        if (ledger.bufferedCount() == 0 && inventory.isEmpty())
            return true;
        if (orderId == NO_ORDER)
            return false;
        for (JobLedger.Entry<ItemKey> entry : ledger.buffer())
            if (entry.orderId == orderId)
                return true;
        return false;
    }

    public boolean canAccept(List<ItemStack> items) {
        int incoming = 0;
        for (ItemStack stack : items)
            incoming += stack.getCount();
        return ledger.bufferedCount() + incoming <= OrdersConfig.bufferCapacity();
    }

    /**
     * Takes all items of an ordered package. {@code context} is the order's recipe info if this box carried
     * it (Create puts it only on the boxes of the first request), else null.
     */
    public void receive(Level level, int orderId, @Nullable PackageOrderWithCrafts context, List<ItemStack> items) {
        long now = level.getGameTime();
        if (context != null && !ledger.knowsOrder(orderId)) {
            List<JobLedger.JobSpec<ItemKey>> valid = new ArrayList<>();
            List<JobLedger.JobSpec<ItemKey>> asked = ChiselEncoding.decodeAll(context);
            for (JobLedger.JobSpec<ItemKey> spec : asked) {
                if (spec.input().equals(spec.target()))
                    continue; // "pass unchanged" sentinel (Repackager leftovers)
                if (validator.isValid(level, spec.input().prototype().getItem(), spec.target().prototype().getItem()))
                    valid.add(spec);
                else
                    RechiseledOrders.LOGGER.debug("Ignoring job {} -> {}: this machine has no such recipe",
                            spec.input(), spec.target());
            }
            java.util.Map<ItemKey, Integer> ordered = new java.util.HashMap<>();
            for (com.simibubi.create.content.logistics.BigItemStack s : context.stacks())
                if (s != null && !s.stack.isEmpty() && s.count > 0)
                    ordered.merge(ItemKey.plain(s.stack.getItem()), s.count, (a, b) -> (int) Math.min((long) a + b, Integer.MAX_VALUE));
            List<JobLedger.JobSpec<ItemKey>> safe = JobLedger.sanitize(valid, ordered, OrdersConfig.bufferCapacity());
            ledger.registerOrder(orderId, safe, now, !asked.isEmpty());
        }
        for (ItemStack stack : items) {
            if (stack.isEmpty())
                continue;
            ledger.deliver(orderId, ItemKey.of(stack), stack.getCount(), now);
            stack.setCount(0);
        }
    }

    /** Contents of a package without order data: chiseled normally (no jobs), like loose items. */
    public void receivePlain(Level level, List<ItemStack> items) {
        int id = plainOrderIds--;
        ledger.registerOrder(id, List.of(), level.getGameTime());
        receive(level, id, null, items);
    }

    /** Ids for plain packages; real Create order ids are random ints, so a collision is practically impossible. */
    private int plainOrderIds = Integer.MIN_VALUE + 1_000_000;

    // ------------------------------------------------------------------ working

    /** Called at the start of every server tick of the machine. Puts the next job item into it. */
    public void tick(KineticBlockEntity be, ProcessingInventory inv, boolean canProcess) {
        Level level = be.getLevel();
        if (level == null || level.isClientSide || ledger.isEmpty())
            return;
        long now = level.getGameTime();
        if (now % 200 == 0)
            ledger.cleanup(now);
        // Only "empty" matters: after handing its output to a belt/depot the chisel keeps remainingTime at 0
        // (not -1) until the next insert restarts it, exactly like a belt feeding it would.
        if (!canProcess || be.getSpeed() == 0 || !inv.isEmpty())
            return;

        int maxFeed = Math.min(64, inv.getSlotLimit(0));
        JobLedger.Action<ItemKey> action = ledger.next(now, OrdersConfig.graceTicks(), maxFeed);
        if (action == null)
            return;

        switch (action.kind()) {
            case FEED, NORMAL -> {
                if (action.kind() == JobLedger.Kind.FEED) {
                    currentInput = action.item();
                    currentTarget = action.target();
                } else {
                    currentInput = null;
                    currentTarget = null;
                }
                ItemStack offered = action.item().stack(action.count());
                ItemStack remainder = inv.insertItem(0, offered, false);
                int taken = action.count() - remainder.getCount();
                if (taken <= 0) {
                    currentInput = null;
                    currentTarget = null;
                    return;
                }
                ledger.commit(action, taken, now);
                be.setChanged();
            }
            case PASS -> {
                // Unchanged item: put it straight in the output slot; the chisel's normal tick ejects it.
                inv.setStackInSlot(1, action.item().stack(action.count()));
                inv.appliedRecipe = true;
                inv.recipeDuration = 1;
                inv.remainingTime = 0;
                ledger.commit(action, action.count(), now);
                be.setChanged();
                be.sendData();
            }
        }
    }

    /**
     * Replacement for the chisel's recipe list while one of our job items is inside: exactly the ordered
     * target. Returns null when the chisel should use its own logic.
     */
    @Nullable
    public List<ItemStack> overrideRecipes(ItemStack inputInChisel) {
        if (currentTarget == null || currentInput == null || inputInChisel.isEmpty())
            return null;
        if (!currentInput.equals(ItemKey.of(inputInChisel)))
            return null;
        return List.of(currentTarget.stack(1));
    }

    /** The chisel converted the item: the job item is done. */
    public void onRecipeApplied() {
        currentInput = null;
        currentTarget = null;
    }

    public void dropAll(Level level, BlockPos pos) {
        for (JobLedger.Entry<ItemKey> entry : ledger.drainBuffer()) {
            int left = entry.count;
            while (left > 0) {
                int n = Math.min(left, entry.item.prototype().getMaxStackSize());
                Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, entry.item.stack(n));
                left -= n;
            }
        }
        ledger.clear();
        currentInput = null;
        currentTarget = null;
    }

    // ------------------------------------------------------------------ persistence

    public CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        ListTag jobs = new ListTag();
        for (JobLedger.Job<ItemKey> job : ledger.jobs()) {
            CompoundTag j = new CompoundTag();
            j.putInt("Order", job.orderId);
            j.put("Input", job.input.prototype().save(registries));
            j.put("Target", job.target.prototype().save(registries));
            j.putInt("Remaining", job.remaining);
            j.putLong("Activity", job.lastActivity);
            jobs.add(j);
        }
        tag.put("Jobs", jobs);
        ListTag buffer = new ListTag();
        for (JobLedger.Entry<ItemKey> entry : ledger.buffer()) {
            CompoundTag e = new CompoundTag();
            e.putInt("Order", entry.orderId);
            e.put("Item", entry.item.prototype().save(registries));
            e.putInt("Count", entry.count);
            e.putLong("Arrival", entry.arrival);
            buffer.add(e);
        }
        tag.put("Buffer", buffer);
        tag.put("Known", new IntArrayTag(new ArrayList<>(ledger.knownOrders())));
        tag.put("WithJobs", new IntArrayTag(new ArrayList<>(ledger.ordersWithJobs())));
        if (currentInput != null && currentTarget != null) {
            tag.put("CurrentInput", currentInput.prototype().save(registries));
            tag.put("CurrentTarget", currentTarget.prototype().save(registries));
        }
        return tag;
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        List<JobLedger.Job<ItemKey>> jobs = new ArrayList<>();
        for (Tag t : tag.getList("Jobs", Tag.TAG_COMPOUND)) {
            CompoundTag j = (CompoundTag) t;
            ItemStack input = ItemStack.parseOptional(registries, j.getCompound("Input"));
            ItemStack target = ItemStack.parseOptional(registries, j.getCompound("Target"));
            if (input.isEmpty() || target.isEmpty())
                continue;
            jobs.add(new JobLedger.Job<>(j.getInt("Order"), ItemKey.plain(input.getItem()), ItemKey.plain(target.getItem()),
                    j.getInt("Remaining"), j.getLong("Activity")));
        }
        List<JobLedger.Entry<ItemKey>> buffer = new ArrayList<>();
        for (Tag t : tag.getList("Buffer", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            ItemStack item = ItemStack.parseOptional(registries, e.getCompound("Item"));
            if (item.isEmpty())
                continue;
            buffer.add(new JobLedger.Entry<>(e.getInt("Order"), ItemKey.of(item), e.getInt("Count"), e.getLong("Arrival")));
        }
        List<Integer> known = new ArrayList<>();
        for (int id : tag.getIntArray("Known"))
            known.add(id);
        List<Integer> withJobs = new ArrayList<>();
        for (int id : tag.getIntArray("WithJobs"))
            withJobs.add(id);
        ledger.restore(jobs, buffer, known, withJobs);
        currentInput = null;
        currentTarget = null;
        if (tag.contains("CurrentInput") && tag.contains("CurrentTarget")) {
            ItemStack in = ItemStack.parseOptional(registries, tag.getCompound("CurrentInput"));
            ItemStack out = ItemStack.parseOptional(registries, tag.getCompound("CurrentTarget"));
            if (!in.isEmpty() && !out.isEmpty()) {
                currentInput = ItemKey.plain(in.getItem());
                currentTarget = ItemKey.plain(out.getItem());
            }
        }
    }
}
