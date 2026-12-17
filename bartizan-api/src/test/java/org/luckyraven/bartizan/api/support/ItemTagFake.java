package org.luckyraven.bartizan.api.support;

import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.item.nbt.ItemNbtAccessor;
import org.luckyraven.keystone.item.nbt.NbtType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-stack tag store for unit tests (Keystone 2.0.0 phase H23). Unlike the testkit's {@code RecordingNbtAccessor}
 * it keeps the tags of each stack apart (by identity, since {@code ItemStack.equals} needs a server), answers
 * {@code getString} the way the native accessor does ({@code ""} for a value that is not text), and models an old
 * NBTAPI root: a stack marked {@link #markOld old} reports {@code true} from {@code migrate} once, for a named key it
 * holds.
 */
public final class ItemTagFake implements ItemNbtAccessor {

	public record Migration(ItemStack stack, List<String> names) {}

	public final List<Migration> migrations = new ArrayList<>();

	private final Map<ItemStack, Map<String, Object>> tags = new IdentityHashMap<>();
	private final Set<ItemStack>                      old  = Collections.newSetFromMap(new IdentityHashMap<>());

	/** Tags {@code stack} with {@code value} under {@code tag} and returns the stack. */
	public ItemStack tag(ItemStack stack, String tag, Object value) {
		tags.computeIfAbsent(stack, s -> new LinkedHashMap<>()).put(tag, value);
		return stack;
	}

	/** Marks {@code stack}'s tags as living in the old NBTAPI root, so {@code migrate} moves them once. */
	public ItemStack markOld(ItemStack stack) {
		old.add(stack);
		return stack;
	}

	public boolean isOld(ItemStack stack) {
		return old.contains(stack);
	}

	@Override
	public boolean isAvailable() {
		return true;
	}

	@Override
	public boolean has(ItemStack stack, String tag) {
		return stack != null && tags.getOrDefault(stack, Map.of()).containsKey(tag);
	}

	@Override
	public Object get(ItemStack stack, String tag) {
		return stack == null ? null : tags.getOrDefault(stack, Map.of()).get(tag);
	}

	@Override
	public String getString(ItemStack stack, String tag) {
		if (!has(stack, tag)) return null;
		return get(stack, tag) instanceof String text ? text : "";
	}

	@Override
	public int getInt(ItemStack stack, String tag) {
		return get(stack, tag) instanceof Number number ? number.intValue() : 0;
	}

	@Override
	public void set(ItemStack stack, String tag, NbtType type, @Nullable Object value) {
		tag(stack, tag, value);
	}

	@Override
	public void remove(ItemStack stack, String tag) {
		Map<String, Object> map = tags.get(stack);
		if (map != null) map.remove(tag);
	}

	@Override
	public boolean migrate(ItemStack stack, Collection<String> names) {
		migrations.add(new Migration(stack, List.copyOf(names)));
		if (!old.contains(stack)) return false;
		for (String name : names) {
			if (has(stack, name)) {
				old.remove(stack);
				return true;
			}
		}
		return false;
	}

	@Override
	public String describe(ItemStack stack) {
		return null;
	}

	/** @return whether {@code migrate} was ever called on exactly this stack */
	public boolean migrated(ItemStack stack) {
		return migrations.stream().anyMatch(m -> m.stack() == stack);
	}

}
