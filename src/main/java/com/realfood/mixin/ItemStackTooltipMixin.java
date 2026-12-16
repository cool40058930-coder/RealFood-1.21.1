package com.realfood.mixin;

import com.realfood.RealFoodMod;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(ItemStack.class)
public abstract class ItemStackTooltipMixin {

    @Inject(method = "getTooltip", at = @At("RETURN"))
    private void realfood$appendTimerTooltip(Item.TooltipContext context, @Nullable PlayerEntity player, TooltipType type, CallbackInfoReturnable<List<Text>> cir) {
        ItemStack stack = (ItemStack) (Object) this;
        if (!RealFoodMod.isPerishable(stack.getItem())) return;

        List<Text> tooltip = cir.getReturnValue();
        RealFoodMod.FoodTimerData data = stack.get(RealFoodMod.FOOD_TIMER);

        long remainingTicks;
        long maxTicks;
        boolean sugared = false;
        int state = 0;

        long now = 0L;
        if (MinecraftClient.getInstance().world != null) {
            now = MinecraftClient.getInstance().world.getTime();
        }

        if (data == null) {
            maxTicks = RealFoodMod.getBaseDuration(stack.getItem());
            remainingTicks = maxTicks;
        } else {
            maxTicks = data.maxTicks();
            sugared = data.sugared();
            state = data.state();
            if (data.expireTick() < 0) {
                remainingTicks = maxTicks;
            } else {
                remainingTicks = Math.max(0L, data.expireTick() - now);
            }
        }

        long totalSeconds = remainingTicks / 20L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        String timeStr = String.format("%02d:%02d", minutes, seconds);

        Formatting color;
        if (state == 2) {
            // Эндер-сундук: заморозка (Фиолетовый)
            color = Formatting.LIGHT_PURPLE;
        } else if (state == 1) {
            // Сундук, Бочка или Шалкер: замедление (Белый)
            color = Formatting.WHITE;
        } else {
            // В инвентаре игрока: Зелёный -> Жёлтый -> Красный
            double ratio = maxTicks > 0 ? (double) remainingTicks / maxTicks : 1.0;
            if (ratio > 0.5) {
                color = Formatting.GREEN;
            } else if (ratio > 0.2) {
                color = Formatting.YELLOW;
            } else {
                color = Formatting.RED;
            }
        }

        MutableText line = Text.literal("Испортится через: " + timeStr).formatted(color);
        if (sugared) {
            line.append(Text.literal(" (Засахарено)").formatted(Formatting.AQUA));
        }

        tooltip.add(line);
    }
}
