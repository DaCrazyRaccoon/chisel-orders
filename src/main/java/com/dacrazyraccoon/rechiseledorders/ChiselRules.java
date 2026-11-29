package com.dacrazyraccoon.rechiseledorders;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.supermartijn642.rechiseled.api.chiseling.ChiselingBlockShape;
import com.supermartijn642.rechiseled.api.chiseling.ChiselingEntry;
import com.supermartijn642.rechiseled.api.chiseling.ChiselingRecipe;
import com.supermartijn642.rechiseled.api.chiseling.ChiselingRecipeManager;
import com.supermartijn642.rechiseled.api.chiseling.ItemWithWorth;
import com.supermartijn642.rechiseled.api.chiseling.conversion.ChiselingConversionHelper;
import com.supermartijn642.rechiseled.api.chiseling.conversion.ConversionResult;

import net.minecraft.world.item.Item;

/**
 * Which chisel jobs are allowed. Mirrors the Mechanical Chisel's own filtered recipe list: the target must be
 * in the same Rechiseled chiseling recipe as the input and convertible from ONE input item with no leftover.
 * (The Mechanical Chisel always outputs one item per input item, whatever the worth values say.)
 */
public final class ChiselRules {

    private ChiselRules() {
    }

    public static boolean isValidTarget(ChiselingRecipeManager manager, Item input, Item target) {
        if (manager == null || input == null || target == null || input == target)
            return false;
        ChiselingRecipe recipe = manager.getRecipeForItem(input);
        if (recipe == null || !recipe.contains(target))
            return false;
        ItemWithWorth from = recipe.getWorth(input);
        ItemWithWorth to = recipe.getWorth(target);
        if (from == null || to == null)
            return false;
        ConversionResult conversion = ChiselingConversionHelper.convert(1, from, to);
        return conversion.leftover() == 0 && conversion.result() > 0;
    }

    /** One orderable recipe: make {@code target} from any one of {@code inputs}. */
    public record Orderable(List<Item> inputs, Item target) {
    }

    /**
     * Every orderable recipe, per Rechiseled group and shape:
     * <ul>
     *   <li>original -> each variant (input: only the original, so an order never uses up chiseled blocks)</li>
     *   <li>any variant -> original (one recipe whose input lists every variant; the Stock Keeper takes
     *       whichever variants are in storage)</li>
     * </ul>
     * The original is the group's base item of that shape (the first entry with a regular item in that shape),
     * e.g. plain black wool for every chipped black wool.
     */
    public static List<Orderable> allOrderable(ChiselingRecipeManager manager) {
        List<Orderable> out = new ArrayList<>();
        if (manager == null)
            return out;
        Set<Item> seenForward = new LinkedHashSet<>();
        Set<Item> seenBackTargets = new LinkedHashSet<>();
        for (ChiselingRecipe recipe : manager.getAllRecipes()) {
            for (ChiselingBlockShape shape : ChiselingBlockShape.values()) {
                Item base = null;
                for (ChiselingEntry entry : recipe.entries()) {
                    if (entry.hasRegularItem(shape)) {
                        base = entry.getRegularItem(shape).item();
                        break;
                    }
                }
                if (base == null)
                    continue;
                List<Item> back = new ArrayList<>();
                for (ChiselingEntry entry : recipe.entries()) {
                    for (ItemWithWorth candidate : new ItemWithWorth[]{
                            entry.hasRegularItem(shape) ? entry.getRegularItem(shape) : null,
                            entry.hasConnectingItem(shape) ? entry.getConnectingItem(shape) : null}) {
                        if (candidate == null || candidate.item() == base)
                            continue;
                        Item variant = candidate.item();
                        if (!seenForward.contains(variant) && isValidTarget(manager, base, variant)) {
                            seenForward.add(variant);
                            out.add(new Orderable(List.of(base), variant));
                        }
                        if (!back.contains(variant) && isValidTarget(manager, variant, base))
                            back.add(variant);
                    }
                }
                if (!back.isEmpty() && seenBackTargets.add(base))
                    out.add(new Orderable(List.copyOf(back), base));
            }
        }
        return out;
    }
}
