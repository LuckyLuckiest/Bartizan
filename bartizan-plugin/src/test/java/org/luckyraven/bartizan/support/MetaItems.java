package org.luckyraven.bartizan.support;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFactory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataAdapterContext;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.luckyraven.bartizan.api.testsupport.BukkitRegistryFixture;
import org.luckyraven.keystone.item.nbt.NbtBridge;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.Mockito.when;

/**
 * Items that keep their name, lore, model number and data, as on a server; {@code BukkitRegistryFixture} alone answers
 * no meta at all. Every {@code ItemStack} made between {@link #install()} and {@link #uninstall()} is one, and the tags
 * of Keystone land in its data. Nothing counts before {@code setItemMeta}, so a test also finds a forgotten write.
 */
public final class MetaItems {

	private static ItemFactory before;

	private MetaItems() {
	}

	/** For {@code @BeforeEach}. */
	public static void install() {
		BukkitRegistryFixture.install();
		NbtBridge.reset();
		before = Bukkit.getItemFactory();
		ItemFactory factory = factory();
		when(Bukkit.getServer().getItemFactory()).thenReturn(factory);
	}

	/** For {@code @AfterEach}. */
	public static void uninstall() {
		when(Bukkit.getServer().getItemFactory()).thenReturn(before);
		NbtBridge.reset();
	}

	private static ItemFactory factory() {
		return (ItemFactory) Proxy.newProxyInstance(
				MetaItems.class.getClassLoader(), new Class<?>[] {ItemFactory.class}, (self, method, args) -> switch (method.getName()) {
					case "getItemMeta" -> new Meta().proxy();
					case "isApplicable" -> true;
					case "asMetaFor" -> args[0];
					case "updateMaterial" -> args[1];
					case "equals" -> args.length == 1 ? self == args[0] : of(args[0]).equals(of(args[1]));
					case "hashCode" -> System.identityHashCode(self);
					default -> null;
				});
	}

	private static Meta of(Object meta) {
		return meta == null ? new Meta() : ((Handle) meta).meta();
	}

	/** Reached through the proxy, because {@code ItemMeta} has far more methods than a test needs. */
	private interface Handle extends ItemMeta, Damageable {

		Meta meta();

		@Override
		Handle clone();

	}

	private static final class Meta {

		private final Map<String, Object> values = new HashMap<>();
		private final Data                data;

		private Meta() {
			this.data = new Data();
		}

		private Meta(Meta source) {
			this.values.putAll(source.values);
			this.data = source.data.copy();
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof Meta meta && meta.values.equals(values) && meta.data.equals(data);
		}

		@Override
		public int hashCode() {
			return values.hashCode();
		}

		private ItemMeta proxy() {
			return (ItemMeta) Proxy.newProxyInstance(MetaItems.class.getClassLoader(),
			                                         new Class<?>[] {Handle.class},
			                                         (self, method, args) -> answer(self, method.getName(),
			                                                                        method.getReturnType(), args));
		}

		private Object answer(Object self, String method, Class<?> type, Object[] args) {
			switch (method) {
				case "meta":
					return this;
				case "clone":
					return new Meta(this).proxy();
				case "getPersistentDataContainer":
					return data;
				case "equals":
					return args[0] instanceof Handle handle && handle.meta().equals(this);
				case "hashCode":
					return hashCode();
				case "toString":
					return values + " " + data.values;
				default:
			}

			String key = method.length() > 3 ? method.substring(3) : "";
			if (method.startsWith("set") && args.length == 1) {
				Object  value = args[0] instanceof List<?> list ? List.copyOf(list) : args[0];
				boolean none  = value == null || value.equals(0) || value.equals(false) || value.equals(List.of());
				if (none) values.remove(key);
				else values.put(key, value);
				return null;
			}
			if (method.startsWith("has") && args == null) return values.containsKey(key);
			if (method.startsWith("get") && args == null && values.containsKey(key)) {
				return values.get(key) instanceof List<?> list ? new ArrayList<>(list) : values.get(key);
			}
			return type == boolean.class ? (Object) false : type == int.class ? 0 : null;
		}

	}

	private static final class Data implements PersistentDataContainer {

		private final Map<NamespacedKey, Object> values = new HashMap<>();

		private Data copy() {
			Data copy = new Data();
			values.forEach((key, value) -> copy.values.put(key, value instanceof Data data ? data.copy() : value));
			return copy;
		}

		@Override
		public <T, Z> void set(NamespacedKey key, PersistentDataType<T, Z> type, Z value) {
			T stored = type.toPrimitive(value, getAdapterContext());
			values.put(key, stored instanceof Data data ? data.copy() : stored);
		}

		@Override
		public <T, Z> boolean has(NamespacedKey key, PersistentDataType<T, Z> type) {
			return type.getPrimitiveType().isInstance(values.get(key));
		}

		@Override
		public <T, Z> Z get(NamespacedKey key, PersistentDataType<T, Z> type) {
			if (!has(key, type)) return null;
			Object value = values.get(key);
			return type.fromPrimitive(type.getPrimitiveType().cast(value instanceof Data data ? data.copy() : value),
			                          getAdapterContext());
		}

		@Override
		public <T, Z> Z getOrDefault(NamespacedKey key, PersistentDataType<T, Z> type, Z defaultValue) {
			Z value = get(key, type);
			return value == null ? defaultValue : value;
		}

		@Override
		public Set<NamespacedKey> getKeys() {
			return Set.copyOf(values.keySet());
		}

		@Override
		public void remove(NamespacedKey key) {
			values.remove(key);
		}

		@Override
		public boolean isEmpty() {
			return values.isEmpty();
		}

		@Override
		public PersistentDataAdapterContext getAdapterContext() {
			return Data::new;
		}

		@Override
		public boolean equals(Object other) {
			if (!(other instanceof Data data) || !data.values.keySet().equals(values.keySet())) return false;
			return values.entrySet().stream()
			             .allMatch(entry -> Arrays.deepEquals(new Object[] {entry.getValue()},
			                                                  new Object[] {data.values.get(entry.getKey())}));
		}

		@Override
		public int hashCode() {
			return values.keySet().hashCode();
		}

		@Override
		public String toString() {
			return values.toString();
		}

	}

}
