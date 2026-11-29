package com.dacrazyraccoon.rechiseledorders.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.dacrazyraccoon.rechiseledorders.ChiselOrderHolder;
import com.dacrazyraccoon.rechiseledorders.ChiselOrderState;
import com.simibubi.create.content.processing.recipe.ProcessingInventory;
import com.supermartijn642.rechiseled.create.mechanical_chisel.MechanicalChiselBlockEntity;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * Gives every Mechanical Chisel an order buffer + job list. The chisel's own processing is untouched; while
 * one of our job items is inside, its recipe list is replaced by exactly the ordered target.
 */
@Mixin(value = MechanicalChiselBlockEntity.class, remap = false)
public abstract class MechanicalChiselBlockEntityMixin implements ChiselOrderHolder {

    @Shadow
    public ProcessingInventory inventory;

    @Shadow
    protected abstract boolean canProcess();

    @Unique
    private final ChiselOrderState rechiseledorders$state = new ChiselOrderState();

    @Override
    public ChiselOrderState rechiseledorders$orders() {
        return rechiseledorders$state;
    }

    @Override
    public ProcessingInventory rechiseledorders$inventory() {
        return inventory;
    }

    @Unique
    private MechanicalChiselBlockEntity rechiseledorders$self() {
        return (MechanicalChiselBlockEntity) (Object) this;
    }

    /** Swap in the chisel's inventory that can open packages (same slots, limits and callback). */
    @Inject(method = "<init>", at = @At("RETURN"))
    private void rechiseledorders$packageInventory(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state, CallbackInfo ci) {
        boolean slotLimit = inventory.getSlotLimit(0) == 1;
        MechanicalChiselBlockEntity self = rechiseledorders$self();
        inventory = new com.dacrazyraccoon.rechiseledorders.PackageOpeningInventory(self, self::start, slotLimit);
        inventory.remainingTime = -1;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void rechiseledorders$feedJobs(CallbackInfo ci) {
        rechiseledorders$state.tick(rechiseledorders$self(), inventory, canProcess());
    }

    @Inject(method = "getRecipes", at = @At("HEAD"), cancellable = true)
    private void rechiseledorders$orderedTarget(CallbackInfoReturnable<List<ItemStack>> cir) {
        List<ItemStack> override = rechiseledorders$state.overrideRecipes(inventory.getStackInSlot(0));
        if (override != null)
            cir.setReturnValue(override);
    }

    @Inject(method = "applyRecipe", at = @At("TAIL"))
    private void rechiseledorders$jobItemDone(CallbackInfo ci) {
        rechiseledorders$state.onRecipeApplied();
    }

    // RETURN, not TAIL: the chisel's write() returns early on every non-client (world save) call.
    @Inject(method = "write", at = @At("RETURN"))
    private void rechiseledorders$save(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket)
            tag.put("RechiseledOrders", rechiseledorders$state.save(registries));
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void rechiseledorders$load(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci) {
        if (!clientPacket && tag.contains("RechiseledOrders"))
            rechiseledorders$state.load(tag.getCompound("RechiseledOrders"), registries);
    }

    @Inject(method = "destroy", at = @At("TAIL"))
    private void rechiseledorders$dropBuffer(CallbackInfo ci) {
        MechanicalChiselBlockEntity self = rechiseledorders$self();
        if (self.getLevel() != null && !self.getLevel().isClientSide)
            rechiseledorders$state.dropAll(self.getLevel(), self.getBlockPos());
    }
}
