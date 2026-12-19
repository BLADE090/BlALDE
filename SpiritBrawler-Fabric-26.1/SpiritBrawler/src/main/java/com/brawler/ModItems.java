package com.brawler;

import java.util.EnumMap;
import java.util.Map;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public final class ModItems {
	public static final Map<Ability, Item> ITEMS = new EnumMap<>(Ability.class);

	private ModItems() {
	}

	public static void init() {
		for (Ability ability : Ability.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
					Identifier.fromNamespaceAndPath(BrawlerMod.MOD_ID, ability.id));
			Item.Properties props = new Item.Properties()
					.setId(key)
					.stacksTo(1)
					.rarity(Rarity.RARE)
					.component(DataComponents.ITEM_NAME,
							Component.literal(ability.displayName).withColor(ability.color));
			Item item = new AbilityItem(props, ability);
			Registry.register(BuiltInRegistries.ITEM, key, item);
			ITEMS.put(ability, item);
		}
	}
}
