package com.realfood.mixin;

import com.realfood.RealFoodMod;
import net.minecraft.component.ComponentType;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Objects;

@Mixin(ItemStack.class)
public abstract class ItemStackMixin {

    @Inject(method = "areItemsAndComponentsEqual", at = @At("HEAD"), cancellable = true)
    private static void realfood$allowFoodStacking(ItemStack stack, ItemStack otherStack, CallbackInfoReturnable<Boolean> cir) {
        if (stack.isEmpty() || otherStack.isEmpty()) return;
        if (stack.getItem() != otherStack.getItem()) return;
        if (!RealFoodMod.isPerishable(stack.getItem())) return;

        RealFoodMod.FoodTimerData data1 = stack.get(RealFoodMod.FOOD_TIMER);
        RealFoodMod.FoodTimerData data2 = otherStack.get(RealFoodMod.FOOD_TIMER);

        // Если таймеры уже одинаковые, пусть работает стандартная проверка Minecraft
        if (Objects.equals(data1, data2)) return;

        boolean sugared1 = data1 != null && data1.sugared();
        boolean sugared2 = data2 != null && data2.sugared();
        if (sugared1 != sugared2) {
            cir.setReturnValue(false);
            return;
        }

        // Проверяем все остальные компоненты (например, эффекты Загадочного рагу или имя с наковальни)
        for (ComponentType<?> type : stack.getComponents().getTypes()) {
            if (type == RealFoodMod.FOOD_TIMER) continue;
            if (!Objects.equals(stack.get(type), otherStack.get(type))) {
                cir.setReturnValue(false);
                return;
            }
        }
        for (ComponentType<?> type : otherStack.getComponents().getTypes()) {
            if (type == RealFoodMod.FOOD_TIMER) continue;
            if (!Objects.equals(stack.get(type), otherStack.get(type))) {
                cir.setReturnValue(false);
                return;
            }
        }

        // Все остальные свойства совпали — объединяем таймеры и разрешаем стакание!
        if (data1 != null && data2 != null) {
            long avgExpire = (data1.expireTick() + data2.expireTick()) / 2L;
            long maxT = Math.max(data1.maxTicks(), data2.maxTicks());
            RealFoodMod.FoodTimerData merged = new RealFoodMod.FoodTimerData(avgExpire, maxT, sugared1, data1.state());
            stack.set(RealFoodMod.FOOD_TIMER, merged);
            otherStack.set(RealFoodMod.FOOD_TIMER, merged);
        }
        cir.setReturnValue(true);
    }
}
