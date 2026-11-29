package com.dacrazyraccoon.rechiseledorders.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.dacrazyraccoon.rechiseledorders.UnpackingBox;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;

import net.minecraft.world.item.ItemStack;

/** Remembers which box is being unwrapped so the chisel's unpacking handler can read its order id. */
@Mixin(value = PackagerBlockEntity.class, remap = false)
public abstract class PackagerBlockEntityMixin {

    @Inject(method = "unwrapBox", at = @At("HEAD"))
    private void rechiseledorders$rememberBox(ItemStack box, boolean simulate, CallbackInfoReturnable<Boolean> cir) {
        UnpackingBox.set(box);
    }

    @Inject(method = "unwrapBox", at = @At("RETURN"))
    private void rechiseledorders$forgetBox(ItemStack box, boolean simulate, CallbackInfoReturnable<Boolean> cir) {
        UnpackingBox.clear();
    }
}
