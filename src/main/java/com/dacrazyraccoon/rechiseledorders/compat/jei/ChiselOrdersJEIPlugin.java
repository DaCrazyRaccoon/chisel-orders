package com.dacrazyraccoon.rechiseledorders.compat.jei;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import com.dacrazyraccoon.rechiseledorders.ChiselRules;
import com.dacrazyraccoon.rechiseledorders.RechiseledOrders;
import com.dacrazyraccoon.rechiseledorders.client.ChiselOrderRecipe;
import com.simibubi.create.compat.jei.StockKeeperTransferHandler;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestMenu;
import com.supermartijn642.rechiseled.api.chiseling.ChiselingRecipe;
import com.supermartijn642.rechiseled.api.chiseling.ChiselingRecipeManager;
import com.supermartijn642.rechiseled.compat.jei.ChiselingJEIPlugin;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * JEI (and EMI through its JEI bridge) page "Mechanical Chiseling": one recipe per chiseled variant, so the
 * Stock Keeper's "+" knows exactly which variant you want. The "+" itself is Create's own Stock Keeper
 * transfer logic, used for this recipe type.
 */
@JeiPlugin
public final class ChiselOrdersJEIPlugin implements IModPlugin {

    public static final RecipeType<RecipeHolder<ChiselOrderRecipe>> TYPE =
            RecipeType.createRecipeHolderType(RechiseledOrders.id("mechanical_chiseling"));

    /** Recipes shown in the last JEI reload (read by the automated client test). */
    public static volatile List<RecipeHolder<ChiselOrderRecipe>> lastRecipes = List.of();

    @Override
    public ResourceLocation getPluginUid() {
        return RechiseledOrders.id("jei_plugin");
    }

    private static Item chiselItem() {
        Item item = BuiltInRegistries.ITEM.get(RechiseledOrders.MECHANICAL_CHISEL);
        return item == Items.AIR ? Items.STONECUTTER : item;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new Category(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        List<RecipeHolder<ChiselOrderRecipe>> recipes = buildRecipes(ChiselingRecipeManager.get(true));
        lastRecipes = recipes;
        registration.addRecipes(TYPE, recipes);
    }

    public static List<RecipeHolder<ChiselOrderRecipe>> buildRecipes(ChiselingRecipeManager manager) {
        List<RecipeHolder<ChiselOrderRecipe>> recipes = new ArrayList<>();
        for (ChiselRules.Orderable o : ChiselRules.allOrderable(manager)) {
            ResourceLocation out = BuiltInRegistries.ITEM.getKey(o.target());
            String from;
            if (o.inputs().size() == 1) {
                ResourceLocation in = BuiltInRegistries.ITEM.getKey(o.inputs().get(0));
                from = in.getNamespace() + "/" + in.getPath();
            } else {
                from = "any_variant";
            }
            ResourceLocation id = RechiseledOrders.id("chisel/" + from + "/" + out.getNamespace() + "/" + out.getPath());
            recipes.add(new RecipeHolder<>(id, new ChiselOrderRecipe(o.inputs(), o.target())));
        }
        return recipes;
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(chiselItem()), TYPE);
    }

    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        registration.addRecipeTransferHandler(new StockKeeperChiselTransfer(
                new StockKeeperTransferHandler(registration.getJeiHelpers())), TYPE);
        // Rechiseled's own "Chiseling" page shows a whole group as one recipe, so its "+" cannot know which
        // variant you want (Create's handler would accept it and silently do nothing). Explain instead.
        registration.addRecipeTransferHandler(new RechiseledGroupTransfer(registration.getTransferHelper()
                .createUserErrorWithTooltip(Component.translatable("rechiseledorders.jei.use_mechanical_chiseling"))),
                ChiselingJEIPlugin.CHISELING_RECIPE_TYPE);
        // Same for Create's "Block Cutting" page (every stonecutting result of one input as a single recipe)
        registration.addRecipeTransferHandler(new BlockCuttingTransfer(registration.getTransferHelper()
                .createUserErrorWithTooltip(Component.translatable("rechiseledorders.jei.use_stonecutting"))),
                BlockCuttingTransfer.TYPE);
    }

    /** "+" on Create's Block Cutting page in the Stock Keeper: a readable error pointing to the Stonecutting page. */
    public record BlockCuttingTransfer(IRecipeTransferError error)
            implements IRecipeTransferHandler<StockKeeperRequestMenu, RecipeHolder<net.minecraft.world.item.crafting.StonecutterRecipe>> {

        public static final RecipeType<RecipeHolder<net.minecraft.world.item.crafting.StonecutterRecipe>> TYPE =
                RecipeType.createRecipeHolderType(ResourceLocation.fromNamespaceAndPath("create", "block_cutting"));

        @Override
        public Class<? extends StockKeeperRequestMenu> getContainerClass() {
            return StockKeeperRequestMenu.class;
        }

        @Override
        public Optional<MenuType<StockKeeperRequestMenu>> getMenuType() {
            return Optional.empty();
        }

        @Override
        public RecipeType<RecipeHolder<net.minecraft.world.item.crafting.StonecutterRecipe>> getRecipeType() {
            return TYPE;
        }

        @Override
        @SuppressWarnings("removal")
        public @Nullable IRecipeTransferError transferRecipe(StockKeeperRequestMenu container,
                                                             RecipeHolder<net.minecraft.world.item.crafting.StonecutterRecipe> recipe,
                                                             IRecipeSlotsView recipeSlots, Player player, boolean maxTransfer, boolean doTransfer) {
            return error;
        }
    }

    /** "+" on Rechiseled's group page in the Stock Keeper: always a readable error pointing to our page. */
    public record RechiseledGroupTransfer(IRecipeTransferError error)
            implements IRecipeTransferHandler<StockKeeperRequestMenu, ChiselingRecipe> {

        @Override
        public Class<? extends StockKeeperRequestMenu> getContainerClass() {
            return StockKeeperRequestMenu.class;
        }

        @Override
        public Optional<MenuType<StockKeeperRequestMenu>> getMenuType() {
            return Optional.empty();
        }

        @Override
        public RecipeType<ChiselingRecipe> getRecipeType() {
            return ChiselingJEIPlugin.CHISELING_RECIPE_TYPE;
        }

        @Override
        @SuppressWarnings("removal")
        public @Nullable IRecipeTransferError transferRecipe(StockKeeperRequestMenu container, ChiselingRecipe recipe,
                                                             IRecipeSlotsView recipeSlots, Player player, boolean maxTransfer, boolean doTransfer) {
            return error;
        }
    }

    /** "+" in the Stock Keeper: delegates to Create's handler, which adds the recipe as a craftable entry. */
    public record StockKeeperChiselTransfer(StockKeeperTransferHandler create)
            implements IRecipeTransferHandler<StockKeeperRequestMenu, RecipeHolder<ChiselOrderRecipe>> {

        @Override
        public Class<? extends StockKeeperRequestMenu> getContainerClass() {
            return StockKeeperRequestMenu.class;
        }

        @Override
        public Optional<MenuType<StockKeeperRequestMenu>> getMenuType() {
            return create.getMenuType();
        }

        @Override
        public RecipeType<RecipeHolder<ChiselOrderRecipe>> getRecipeType() {
            return TYPE;
        }

        @Override
        @SuppressWarnings("removal")
        public @Nullable IRecipeTransferError transferRecipe(StockKeeperRequestMenu container, RecipeHolder<ChiselOrderRecipe> recipe,
                                                             IRecipeSlotsView recipeSlots, Player player, boolean maxTransfer, boolean doTransfer) {
            return create.transferRecipe(container, recipe, recipeSlots, player, maxTransfer, doTransfer);
        }
    }

    static final class Category implements IRecipeCategory<RecipeHolder<ChiselOrderRecipe>> {
        private final IDrawable icon;
        private final IDrawableStatic arrow;

        Category(IGuiHelper gui) {
            this.icon = gui.createDrawableItemLike(chiselItem());
            this.arrow = gui.getRecipeArrow();
        }

        @Override
        public RecipeType<RecipeHolder<ChiselOrderRecipe>> getRecipeType() {
            return TYPE;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("rechiseledorders.jei.mechanical_chiseling");
        }

        @Override
        public IDrawable getIcon() {
            return icon;
        }

        @Override
        public int getWidth() {
            return 140;
        }

        @Override
        public int getHeight() {
            return 38;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<ChiselOrderRecipe> holder, IFocusGroup focuses) {
            ChiselOrderRecipe recipe = holder.value();
            // Several inputs = "any of these" (EMI/JEI cycle through them, like Rechiseled's own page).
            builder.addSlot(RecipeIngredientRole.INPUT, 34, 5).setStandardSlotBackground()
                    .addIngredients(VanillaTypes.ITEM_STACK, recipe.inputs().stream().map(ItemStack::new).toList());
            builder.addSlot(RecipeIngredientRole.OUTPUT, 90, 5).setStandardSlotBackground()
                    .addIngredient(VanillaTypes.ITEM_STACK, new ItemStack(recipe.target()));
        }

        @Override
        public void draw(RecipeHolder<ChiselOrderRecipe> recipe, IRecipeSlotsView slots, GuiGraphics graphics,
                         double mouseX, double mouseY) {
            arrow.draw(graphics, 58, 5);
            // Chiseled variants of one block often look alike at slot size: name the result under the recipe.
            Font font = Minecraft.getInstance().font;
            String name = new ItemStack(recipe.value().target()).getHoverName().getString();
            if (font.width(name) > getWidth())
                name = font.plainSubstrByWidth(name, getWidth() - font.width("...")) + "...";
            graphics.drawString(font, name, (getWidth() - font.width(name)) / 2, 28, 0xFF404040, false);
        }

        @Override
        public ResourceLocation getRegistryName(RecipeHolder<ChiselOrderRecipe> recipe) {
            return recipe.id();
        }
    }
}
