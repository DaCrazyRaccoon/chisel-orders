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
import com.dacrazyraccoon.rechiseledorders.ItemKey;
import com.dacrazyraccoon.rechiseledorders.PackageOpeningInventory;
import com.dacrazyraccoon.rechiseledorders.SawRules;
import com.simibubi.create.content.kinetics.saw.SawBlockEntity;
import com.simibubi.create.content.processing.recipe.ProcessingInventory;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Saw orders: the Mechanical Saw gets the same order buffer and job list as the chisel. While one of our job items
 * is inside, the saw's recipe list is exactly the recipe that makes the ordered item. Packages without saw jobs
 * keep Create's own behaviour (the saw opens them and passes the contents through).
 */
@Mixin(value = SawBlockEntity.class, remap = false)
public abstract class SawBlockEntityMixin implements ChiselOrderHolder {

    @Shadow
    public ProcessingInventory inventory;

    @Shadow
    protected abstract boolean canProcess();

    @Unique
    private final ChiselOrderState rechiseledorders$state = new ChiselOrderState(SawRules::isValid);

    @Override
    public ChiselOrderState rechiseledorders$orders() {
        return rechiseledorders$state;
    }

    @Override
    public ProcessingInventory rechiseledorders$inventory() {
        return inventory;
    }

    @Override
    public boolean rechiseledorders$onlyJobPackages() {
        return true;
    }

    @Unique
    private SawBlockEntity rechiseledorders$self() {
        return (SawBlockEntity) (Object) this;
    }

    /** Swap in the saw's inventory that can take ordered packages (same slots, limits and callback). */
    @Inject(method = "<init>", at = @At("RETURN"))
    private void rechiseledorders$packageInventory(BlockEntityType<?> type, BlockPos pos, BlockState state, CallbackInfo ci) {
        boolean slotLimit = inventory.getSlotLimit(0) == 1;
        SawBlockEntity self = rechiseledorders$self();
        inventory = new PackageOpeningInventory(self, self::start, slotLimit);
        inventory.remainingTime = -1;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void rechiseledorders$feedJobs(CallbackInfo ci) {
        rechiseledorders$state.tick(rechiseledorders$self(), inventory, canProcess());
    }

    @Inject(method = "getRecipes", at = @At("HEAD"), cancellable = true)
    private void rechiseledorders$orderedRecipe(CallbackInfoReturnable<List<RecipeHolder<? extends Recipe<?>>>> cir) {
        ItemKey input = rechiseledorders$state.currentInput();
        ItemKey target = rechiseledorders$state.currentTarget();
        ItemStack inSaw = inventory.getStackInSlot(0);
        if (input == null || target == null || inSaw.isEmpty() || !input.equals(ItemKey.of(inSaw)))
            return;
        SawRules.findRecipe(rechiseledorders$self().getLevel(), input.prototype().getItem(), target.prototype().getItem())
                .ifPresent(recipe -> cir.setReturnValue(List.of(recipe)));
    }

    @Inject(method = "applyRecipe", at = @At("TAIL"))
    private void rechiseledorders$jobItemDone(CallbackInfo ci) {
        rechiseledorders$state.onRecipeApplied();
    }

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
        SawBlockEntity self = rechiseledorders$self();
        if (self.getLevel() != null && !self.getLevel().isClientSide)
            rechiseledorders$state.dropAll(self.getLevel(), self.getBlockPos());
    }
}
