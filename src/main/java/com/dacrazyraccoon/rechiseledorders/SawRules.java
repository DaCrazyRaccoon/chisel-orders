package com.dacrazyraccoon.rechiseledorders;

import java.util.Optional;

import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.infrastructure.config.AllConfigs;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * Which saw jobs are allowed: the Mechanical Saw must have a recipe that turns the input into the target, the same
 * recipes the saw itself uses (Create's cutting recipes, plus stonecutting when Create's
 * "allowStonecuttingOnSaw" setting is on, ignoring recipes Create marks as not for automation).
 */
public final class SawRules {

    private SawRules() {
    }

    public static boolean stonecuttingAllowed() {
        try {
            return AllConfigs.server().recipes.allowStonecuttingOnSaw.get();
        } catch (RuntimeException notLoaded) {
            return true;
        }
    }

    public static boolean isSawRecipeType(RecipeType<?> type) {
        return type == AllRecipeTypes.CUTTING.getType() || (type == RecipeType.STONECUTTING && stonecuttingAllowed());
    }

    /** The saw recipe that makes {@code target} from {@code input}, if any. */
    public static Optional<RecipeHolder<? extends Recipe<?>>> findRecipe(Level level, Item input, Item target) {
        if (level == null || input == null || target == null || input == target)
            return Optional.empty();
        ItemStack in = new ItemStack(input);
        for (RecipeHolder<?> holder : level.getRecipeManager().getRecipes()) {
            Recipe<?> recipe = holder.value();
            if (!isSawRecipeType(recipe.getType()) || AllRecipeTypes.shouldIgnoreInAutomation(holder))
                continue;
            if (recipe.getIngredients().isEmpty())
                continue;
            Ingredient first = recipe.getIngredients().get(0);
            if (!first.test(in))
                continue;
            ItemStack result = recipe.getResultItem(level.registryAccess());
            if (result.isEmpty() || result.getItem() != target)
                continue;
            return Optional.of(holder);
        }
        return Optional.empty();
    }

    public static boolean isValid(Level level, Item input, Item target) {
        return findRecipe(level, input, target).isPresent();
    }
}
