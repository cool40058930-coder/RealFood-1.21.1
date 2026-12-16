package com.realfood;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.component.ComponentType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialRecipeSerializer;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class RealFoodMod implements ModInitializer {
    public static final String MOD_ID = "realfood";

    // Компонент хранения данных о гниении (Fabric / Minecraft 1.21.1)
    // state: 0 = Инвентарь (1x), 1 = Сундук/Бочка/Шалкер (Белый), 2 = Эндер-сундук (Фиолетовый)
    public record FoodTimerData(long expireTick, long maxTicks, boolean sugared, int state) {
        public static final Codec<FoodTimerData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("expire_tick").forGetter(FoodTimerData::expireTick),
                Codec.LONG.fieldOf("max_ticks").forGetter(FoodTimerData::maxTicks),
                Codec.BOOL.fieldOf("sugared").forGetter(FoodTimerData::sugared),
                Codec.INT.optionalFieldOf("state", 0).forGetter(FoodTimerData::state)
        ).apply(instance, FoodTimerData::new));
    }

    public static final ComponentType<FoodTimerData> FOOD_TIMER = Registry.register(
            Registries.DATA_COMPONENT_TYPE,
            Identifier.of(MOD_ID, "food_timer"),
            ComponentType.<FoodTimerData>builder()
                    .codec(FoodTimerData.CODEC)
                    .packetCodec(PacketCodecs.codec(FoodTimerData.CODEC))
                    .build()
    );

    public static final RecipeSerializer<SugarPreserveRecipe> SUGAR_PRESERVE_SERIALIZER = Registry.register(
            Registries.RECIPE_SERIALIZER,
            Identifier.of(MOD_ID, "crafting_special_sugar_preserve"),
            new SpecialRecipeSerializer<>(SugarPreserveRecipe::new)
    );

    // Таблица длительности жизни еды в тиках (1 минута = 1200 тиков)
    private static final Map<Item, Long> FOOD_DURATIONS = new HashMap<>();

    static {
        // 1. Царство Ягод
        reg(Items.SWEET_BERRIES, 4);
        reg(Items.MELON_SLICE, 4);
        reg(Items.GLOW_BERRIES, 5);
        reg(Items.MELON, 11);

        // 2. Царство Мяса (Сырое)
        reg(Items.RABBIT, 6);
        reg(Items.PORKCHOP, 7);
        reg(Items.BEEF, 7);
        reg(Items.MUTTON, 7);
        reg(Items.COD, 7);
        reg(Items.SALMON, 7);
        reg(Items.CHICKEN, 8);
        reg(Items.TROPICAL_FISH, 9);
        reg(Items.PUFFERFISH, 9);

        // 2. Царство Мяса (Жареное)
        reg(Items.COOKED_RABBIT, 10);
        reg(Items.COOKED_PORKCHOP, 11);
        reg(Items.COOKED_BEEF, 11);
        reg(Items.COOKED_MUTTON, 11);
        reg(Items.COOKED_COD, 11);
        reg(Items.COOKED_SALMON, 11);
        reg(Items.COOKED_CHICKEN, 12);

        // 3. Царство Овощей
        reg(Items.CARROT, 9);
        reg(Items.POTATO, 9);
        reg(Items.BEETROOT, 9);
        reg(Items.BAKED_POTATO, 14);

        // 4. Царство Золотых + Яблоко
        reg(Items.APPLE, 3);
        reg(Items.GOLDEN_APPLE, 25);
        reg(Items.GOLDEN_CARROT, 30);

        // 5. Царство Выпечки
        reg(Items.BREAD, 15);
        reg(Items.PUMPKIN_PIE, 40);
        reg(Items.CAKE, 45);
        reg(Items.COOKIE, 90);

        // 6. Царство Рагу
        reg(Items.RABBIT_STEW, 30);
        reg(Items.BEETROOT_SOUP, 35);
        reg(Items.MUSHROOM_STEW, 35);
        reg(Items.SUSPICIOUS_STEW, 45);

        // 7. Дополнительные ингредиенты
        reg(Items.WHEAT, 15);
        reg(Items.COCOA_BEANS, 40);
        reg(Items.PUMPKIN, 45);
    }

    private static void reg(Item item, int minutes) {
        FOOD_DURATIONS.put(item, minutes * 1200L);
    }

    public static boolean isPerishable(Item item) {
        return FOOD_DURATIONS.containsKey(item);
    }

    public static long getBaseDuration(Item item) {
        return FOOD_DURATIONS.getOrDefault(item, 0L);
    }

    @Override
    public void onInitialize() {
        // Проверка инвентаря раз в секунду (каждые 20 тиков) — 0 нагрузки на FPS в Zalith Launcher
        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
    }

    private void onServerTick(MinecraftServer server) {
        if (server.getTicks() % 20 != 0) return;

        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            World world = player.getWorld();
            long now = world.getTime();
            PlayerInventory inv = player.getInventory();

            for (int i = 0; i < inv.size(); i++) {
                ItemStack stack = inv.getStack(i);
                if (stack.isEmpty()) continue;

                // Проверяем шалкеры в инвентаре (замедление 3x)
                if (stack.contains(DataComponentTypes.CONTAINER)) {
                    tickShulkerInInventory(stack, now);
                    continue;
                }

                ItemStack updated = processStackInInventory(stack, now);
                if (updated != stack) {
                    inv.setStack(i, updated);
                }
            }
        }
    }

    // Обновление еды в инвентаре игрока (скорость 1x)
    public static ItemStack processStackInInventory(ItemStack stack, long now) {
        if (!isPerishable(stack.getItem())) return stack;

        FoodTimerData data = stack.get(FOOD_TIMER);
        if (data == null) {
            long dur = getBaseDuration(stack.getItem());
            // Округляем до 1 минуты (1200 тиков) для идеального стакания
            long roundedNow = (now / 1200L) * 1200L;
            stack.set(FOOD_TIMER, new FoodTimerData(roundedNow + dur, dur, false, 0));
            return stack;
        }

        long remaining = data.expireTick() - now;

        // Если еда только что достали из хранилища (state != 0), пересчитываем её оставшееся время под 1x
        if (data.state() != 0) {
            remaining = Math.min(remaining, data.maxTicks());
            stack.set(FOOD_TIMER, new FoodTimerData(now + remaining, data.maxTicks(), data.sugared(), 0));
        }

        if (remaining <= 0) {
            return getRottenResult(stack, now);
        }
        return stack;
    }

    // Обновление еды внутри шалкера, лежащего в инвентаре (скорость 3x медленнее -> +2/3 секунды каждые 20 тиков)
    private void tickShulkerInInventory(ItemStack shulkerStack, long now) {
        ContainerComponent container = shulkerStack.get(DataComponentTypes.CONTAINER);
        if (container == null) return;

        List<ItemStack> items = new ArrayList<>();
        container.stream().forEach(items::add);
        boolean changed = false;

        for (int i = 0; i < items.size(); i++) {
            ItemStack inner = items.get(i);
            if (inner.isEmpty() || !isPerishable(inner.getItem())) continue;

            FoodTimerData data = inner.get(FOOD_TIMER);
            if (data == null) {
                long dur = getBaseDuration(inner.getItem());
                long roundedNow = (now / 1200L) * 1200L;
                inner.set(FOOD_TIMER, new FoodTimerData(roundedNow + dur, dur, false, 1));
                changed = true;
            } else {
                // Замедление 3x: за 20 тиков реального времени тратится ~7 тиков (прибавляем 13 тиков)
                long newExpire = data.expireTick() + 13L;
                if (newExpire - now <= 0) {
                    items.set(i, getRottenResult(inner, now));
                } else {
                    inner.set(FOOD_TIMER, new FoodTimerData(newExpire, data.maxTicks(), data.sugared(), 1));
                }
                changed = true;
            }
        }

        if (changed) {
            shulkerStack.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(items));
        }
    }

    // Что происходит при истечении таймера
    public static ItemStack getRottenResult(ItemStack original, long now) {
        Item item = original.getItem();
        int count = original.getCount();
        long roundedNow = (now / 1200L) * 1200L;

        // Золотое яблоко -> Обычное яблоко (3 мин)
        if (item == Items.GOLDEN_APPLE) {
            ItemStack apple = new ItemStack(Items.APPLE, count);
            long dur = getBaseDuration(Items.APPLE);
            apple.set(FOOD_TIMER, new FoodTimerData(roundedNow + dur, dur, false, 0));
            return apple;
        }
        // Золотая морковь -> Обычная морковь (9 мин)
        if (item == Items.GOLDEN_CARROT) {
            ItemStack carrot = new ItemStack(Items.CARROT, count);
            long dur = getBaseDuration(Items.CARROT);
            carrot.set(FOOD_TIMER, new FoodTimerData(roundedNow + dur, dur, false, 0));
            return carrot;
        }

        // Всё остальное превращается в Гнилую плоть
        return new ItemStack(Items.ROTTEN_FLESH, count);
    }
    }
