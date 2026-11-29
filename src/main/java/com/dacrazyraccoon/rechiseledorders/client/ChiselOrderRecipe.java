package com.dacrazyraccoon.rechiseledorders.client;

import java.util.List;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

/**
 * "Make one {@code target} from one {@code input} in a Mechanical Chisel". Client-side only: shown in
 * JEI/EMI and handed to Create's Stock Keeper as a craftable entry. It is never registered, saved or synced
 * (the type and serializer below are deliberately unregistered), so the server and vanilla clients never
 * see it.
 */
public final class ChiselOrderRecipe implements Recipe<SingleRecipeInput> {

    public static final RecipeType<ChiselOrderRecipe> TYPE = new RecipeType<>() {
        @Override
        public String toString() {
            return "rechiseledorders:mechanical_chiseling";
        }
    };

    private static final RecipeSerializer<ChiselOrderRecipe> SERIALIZER = new RecipeSerializer<>() {
        @Override
        public MapCodec<ChiselOrderRecipe> codec() {
            throw new UnsupportedOperationException("Chisel order recipes are client-side only");
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ChiselOrderRecipe> streamCodec() {
            throw new UnsupportedOperationException("Chisel order recipes are client-side only");
        }
    };

    private final List<Item> inputs;
    private final Item target;
    private final NonNullList<Ingredient> ingredients;

    /** @param inputs items the chisel may start from (any one per output item) */
    public ChiselOrderRecipe(List<Item> inputs, Item target) {
        this.inputs = List.copyOf(inputs);
        this.target = target;
        this.ingredients = NonNullList.of(Ingredient.EMPTY, Ingredient.of(this.inputs.toArray(new Item[0])));
    }

    public List<Item> inputs() {
        return inputs;
    }

    /** The first (for "original -> variant" recipes: the only) input. */
    public Item input() {
        return inputs.get(0);
    }

    public Item target() {
        return target;
    }

    @Override
    public boolean matches(SingleRecipeInput in, Level level) {
        return inputs.contains(in.item().getItem());
    }

    @Override
    public ItemStack assemble(SingleRecipeInput in, HolderLookup.Provider registries) {
        return new ItemStack(target);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return new ItemStack(target);
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return ingredients;
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public RecipeType<?> getType() {
        return TYPE;
    }
}
