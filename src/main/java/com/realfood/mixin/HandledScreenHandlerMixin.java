package com.realfood.mixin;

import com.realfood.RealFoodMod;
import net.minecraft.block.entity.BarrelBlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.DoubleInventory;
import net.minecraft.inventory.EnderChestInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerListener;
import net.minecraft.screen.slot.Slot;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenHandler.class)
public abstract class HandledScreenHandlerMixin {

    @Shadow @Final public DefaultedList<Slot> slots;

    @Inject(method = "addListener", at = @At("HEAD"))
    private void realfood$onContainerOpen(ScreenHandlerListener listener, CallbackInfo ci) {
        PlayerEntity player = realfood$findPlayer();
        if (player == null || player.getWorld().isClient) return;

        World world = player.getWorld();
        long now = world.getTime();
        double factor = realfood$getStorageFactor();
        if (factor < 0) return;

        for (Slot slot : this.slots) {
            if (slot.inventory instanceof PlayerInventory) continue;
            ItemStack stack = slot.getStack();
            if (stack.isEmpty() || !RealFoodMod.isPerishable(stack.getItem())) continue;

            RealFoodMod.FoodTimerData data = stack.get(RealFoodMod.FOOD_TIMER);
            if (data == null) {
                long dur = RealFoodMod.getBaseDuration(stack.getItem());
                long roundedNow = (now / 1200L) * 1200L;
                int state = (factor == 0.0) ? 2 : 1;
                stack.set(RealFoodMod.FOOD_TIMER, new RealFoodMod.FoodTimerData(roundedNow + dur, dur, false, state));
                continue;
            }

            if (factor == 0.0) {
                // Эндер-сундук: восстанавливаем замороженное время
                long rem = (data.expireTick() < 0) ? -data.expireTick() : Math.max(0L, data.expireTick() - now);
                stack.set(RealFoodMod.FOOD_TIMER, new RealFoodMod.FoodTimerData(now + rem, data.maxTicks(), data.sugared(), 2));
            } else if (data.state() == 1) {
                // Сундук / Бочка / Шалкер: пересчитываем реальный остаток с учётом замедления
                long stretchedRem = Math.max(0L, data.expireTick() - now);
                long actualRem = (long) (stretchedRem / factor);
                if (actualRem <= 0) {
                    slot.setStack(RealFoodMod.getRottenResult(stack, now));
                } else {
                    stack.set(RealFoodMod.FOOD_TIMER, new RealFoodMod.FoodTimerData(now + actualRem, data.maxTicks(), data.sugared(), 1));
                }
            }
        }
    }

    @Inject(method = "onClosed", at = @At("HEAD"))
    private void realfood$onContainerClose(PlayerEntity player, CallbackInfo ci) {
        if (player == null || player.getWorld().isClient) return;

        long now = player.getWorld().getTime();
        double factor = realfood$getStorageFactor();
        if (factor < 0) return;

        for (Slot slot : this.slots) {
            if (slot.inventory instanceof PlayerInventory) continue;
            ItemStack stack = slot.getStack();
            if (stack.isEmpty() || !RealFoodMod.isPerishable(stack.getItem())) continue;

            RealFoodMod.FoodTimerData data = stack.get(RealFoodMod.FOOD_TIMER);
            long rem;
            long maxT;
            boolean sugared;

            if (data == null) {
                maxT = RealFoodMod.getBaseDuration(stack.getItem());
                rem = maxT;
                sugared = false;
            } else {
                maxT = data.maxTicks();
                sugared = data.sugared();
                if (data.expireTick() < 0) {
                    rem = (data.state() == 2) ? -data.expireTick() : maxT;
                } else {
                    rem = Math.max(0L, data.expireTick() - now);
                }
            }

            if (rem <= 0) {
                slot.setStack(RealFoodMod.getRottenResult(stack, now));
                continue;
            }

            if (factor == 0.0) {
                // Эндер-сундук: сохраняем точный остаток со знаком минус (заморозка)
                stack.set(RealFoodMod.FOOD_TIMER, new RealFoodMod.FoodTimerData(-rem, maxT, sugared, 2));
            } else {
                // Сундук (1.5x), Бочка (2.0x), Шалкер (3.0x): растягиваем таймер
                long stretchedExpire = now + (long) (rem * factor);
                stack.set(RealFoodMod.FOOD_TIMER, new RealFoodMod.FoodTimerData(stretchedExpire, maxT, sugared, 1));
            }
        }
    }

    @Unique
    private PlayerEntity realfood$findPlayer() {
        for (Slot slot : this.slots) {
            if (slot.inventory instanceof PlayerInventory playerInv) {
                return playerInv.player;
            }
        }
        return null;
    }

    @Unique
    private double realfood$getStorageFactor() {
        for (Slot slot : this.slots) {
            Inventory inv = slot.inventory;
            if (inv instanceof PlayerInventory) continue;
            if (inv instanceof EnderChestInventory) return 0.0;
            if (inv instanceof ShulkerBoxBlockEntity) return 3.0;
            if (inv instanceof BarrelBlockEntity) return 2.0;
            if (inv instanceof ChestBlockEntity || inv instanceof DoubleInventory) return 1.5;
        }
        return -1.0;
    }
              }
