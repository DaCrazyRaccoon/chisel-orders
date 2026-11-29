package com.dacrazyraccoon.rechiseledorders.clienttest;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

/** DEV ONLY: hands the JEI runtime to the automated test so it can press "+" the way JEI does. */
@JeiPlugin
public final class TestJeiPlugin implements IModPlugin {

    static volatile IJeiRuntime runtime;

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("rechiseledorders_clienttest", "runtime");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
    }
}
