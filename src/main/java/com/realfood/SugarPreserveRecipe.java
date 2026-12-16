package com.realfood;

import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialCraftingRecipe;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.recipe.input.CraftingRecipeInput;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.world.World;

public class SugarPreserveRecipe extends SpecialCraftingRecipe {

    public SugarPreserveRecipe(CraftingRecipeCategory category) {
        super(category);
    }

    @Override
    public boolean matches(CraftingRecipeInput input, World world) {
        int foodCount = 0;
        int sugarCount = 0;

        for (int i = 0; i < input.getSize(); i++) {
            ItemStack stack = input.getStackInSlot(i);
            if (stack.isEmpty()) continue;

            if (stack.isOf(Items.SUGAR)) {
                sugarCount++;
            } else if (RealFoodMod.isPerishable(stack.getItem())) {
                RealFoodMod.FoodTimerData data = stack.get(RealFoodMod.FOOD_TIMER);
                // Повторно засахарить уже обработанную еду нельзя
                if (data != null && data.sugared()) {
                    return false;
                }
                foodCount++;
            } else {
                return false;
            }
        }

        return foodCount == 1 && sugarCount == 1;
    }

    @Override
    public ItemStack craft(CraftingRecipeInput input, RegistryWrapper.WrapperLookup lookup) {
        ItemStack foodStack = ItemStack.EMPTY;

        for (int i = 0; i < input.getSize(); i++) {
            ItemStack stack = input.getStackInSlot(i);
            if (!stack.isEmpty() && RealFoodMod.isPerishable(stack.getItem())) {
                foodStack = stack.copyWithCount(1);
                break;
            }
        }

        if (foodStack.isEmpty()) return ItemStack.EMPTY;

        long baseMax = RealFoodMod.getBaseDuration(foodStack.getItem());
        long newMax = (long) (baseMax * 2.5);

        RealFoodMod.FoodTimerData oldData = foodStack.get(RealFoodMod.FOOD_TIMER);
        if (oldData != null) {
            long currentRemaining = Math.max(200L, oldData.expireTick() - (oldData.expireTick() - oldData.maxTicks()));
            // Увеличиваем оставшееся время пропорционально (x2.5), но не больше нового максимума
            long approxWorldTime = oldData.expireTick() - oldData.maxTicks();
            long left = Math.max(0L, oldData.expireTick() - approxWorldTime);
            long boostedLeft = (long) (left * 2.5);
            foodStack.set(RealFoodMod.FOOD_TIMER, new RealFoodMod.FoodTimerData(
                    approxWorldTime + boostedLeft,
                    newMax,
                    true,
                    0
            ));
        } else {
            // Если предмет ещё ни разу не тикал, при первом тике или в тултипе ему проставится полный срок
            foodStack.set(RealFoodMod.FOOD_TIMER, new RealFoodMod.FoodTimerData(
                    -newMax,
                    newMax,
                    true,
                    0
            ));
        }

        return foodStack;
    }

    @Override
    public boolean fits(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return RealFoodMod.SUGAR_PRESERVE_SERIALIZER;
    }
}
