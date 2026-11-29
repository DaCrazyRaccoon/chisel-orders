package com.dacrazyraccoon.rechiseledorders;

import com.simibubi.create.content.processing.recipe.ProcessingInventory;

/** Implemented by mixin on the Mechanical Chisel and the Mechanical Saw block entities. */
public interface ChiselOrderHolder {
    ChiselOrderState rechiseledorders$orders();

    /** The machine's processing inventory. */
    ProcessingInventory rechiseledorders$inventory();

    /**
     * True for the saw: it only takes over packages that carry jobs for it. Every other package keeps Create's
     * behaviour (the saw just opens it), so existing saw unpacking setups are unchanged.
     */
    default boolean rechiseledorders$onlyJobPackages() {
        return false;
    }
}
