package org.luckyraven.bartizan.configuration.parser;

import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.persistence.config.ConfigNode;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.MappingNode;
import org.luckyraven.keystone.persistence.config.NodeReader;
import org.luckyraven.keystone.persistence.config.ScalarNode;
import org.luckyraven.keystone.persistence.config.Severity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

/**
 * Reads the numbers of one block of a gun file. A wrong number never breaks the gun: the number of the class is used
 * and one line says so, with the file and the line.
 */
final class GunNumbers {

	private final NodeReader            merged;
	@Nullable private final MappingNode own;
	private final MappingNode           classBlock;
	private final String                className;
	private final String                prefix;
	private final Set<String>           fromClass;
	private final Map<String, String>   shown;

	/**
	 * @param root the merged file; its reader has to see that the block was read, else it reports it as unknown
	 * @param fromClass collects the keys the file left to its class, such as {@code Stats.Damage}
	 */
	static GunNumbers open(GunFile file, NodeReader root, String block, Set<String> fromClass) {
		return new GunNumbers(root, file.own(), file.classBlock(), file.kind().getKey(), "", fromClass,
		                      new LinkedHashMap<>()).block(block);
	}

	private GunNumbers(NodeReader merged, @Nullable MappingNode own, MappingNode classBlock, String className,
	                   String prefix, Set<String> fromClass, Map<String, String> shown) {
		this.merged     = merged;
		this.own        = own;
		this.classBlock = classBlock;
		this.className  = className;
		this.prefix     = prefix;
		this.fromClass  = fromClass;
		this.shown      = shown;
	}

	@Nullable
	private static MappingNode child(@Nullable MappingNode parent, String key) {
		return parent != null && parent.get(key) instanceof MappingNode block ? block : null;
	}

	/** A block inside this one. When the file wrote something else there, the block of the class counts. */
	GunNumbers block(String key) {
		MappingNode classChild = child(classBlock, key);
		ConfigNode  node       = merged.get(key).node();
		if (!(node instanceof MappingNode)) {
			warn(node, key, "a block with numbers is needed here. Using the numbers of the class " + className + ".");
			node = classChild;
		}
		return new GunNumbers(NodeReader.of((MappingNode) node, merged.report()), child(own, key), classChild, className,
		                      prefix + key + ".", fromClass, shown);
	}

	/** Whether the gun file itself has this key. */
	boolean isOwn(String key) {
		return own != null && own.has(key);
	}

	/** The numbers read so far, shared with all blocks. */
	Map<String, String> shown() {
		return shown;
	}

	double number(String key, double lowest, double highest) {
		return show(key, read(key, lowest, highest));
	}

	private double show(String key, double value) {
		shown.put(prefix + key, plain(value));
		return value;
	}

	private double read(String key, double lowest, double highest) {
		if (!isOwn(key)) fromClass.add(prefix + key);

		ConfigNode node  = merged.get(key).node();
		Double     value = parse(node);
		if (value == null) {
			value = ofClass(key);
			fromClass.add(prefix + key);
			warn(node, key, "\"" + text(node) + "\" is not a number. Using " + plain(value) + " from the class " +
			                className + ".");
			return value;
		}
		if (value > highest) {
			warn(node, key, plain(value) + " is too high, the most is " + plain(highest) + ". Using " + plain(highest) + ".");
			return highest;
		}
		if (value < lowest) {
			warn(node, key, plain(value) + " is too low, the least is " + plain(lowest) + ". Using " + plain(lowest) + ".");
			return lowest;
		}
		return value;
	}

	int whole(String key, int lowest, int highest) {
		return (int) Math.round(number(key, lowest, highest));
	}

	/**
	 * A number that belongs to another one, such as {@code Damage_Far} to {@code Damage}. When the file leaves it out, it
	 * keeps the share it has in the class, so a gun with half the damage does not hit harder far away than up close.
	 */
	double partner(String key, String of, double value, double highest) {
		if (isOwn(key) || ofClass(of) == 0) return number(key, 0, highest);

		return show(key, number(key, 0, highest) * value / ofClass(of));
	}

	boolean flag(String key) {
		if (!isOwn(key)) fromClass.add(prefix + key);

		ConfigNode node = merged.get(key).node();
		String     text = text(node).trim().toLowerCase(Locale.ROOT);
		shown.put(prefix + key, text);
		if (text.equals("true") || text.equals("yes") || text.equals("on")) return true;
		if (text.equals("false") || text.equals("no") || text.equals("off")) return false;

		warn(node, key, "\"" + text(node) + "\" is not true or false. Using " + text(classBlock.get(key)) +
		                " from the class " + className + ".");
		return Boolean.parseBoolean(text(classBlock.get(key)));
	}

	void warn(@Nullable ConfigNode node, String key, String message) {
		String path = merged.mapping().path();
		merged.report().add(Severity.WARNING, node != null ? node.location() : merged.mapping().location(),
		                    path == null || path.isEmpty() ? key : path + "." + key, message, "gun.number");
	}

	void warn(String key, String message) {
		warn(merged.get(key).node(), key, message);
	}

	NodeReader reader() {
		return merged;
	}

	private double ofClass(String key) {
		Double value = parse(classBlock.get(key));
		if (value == null) throw new IllegalStateException("gun_classes.yml: " + className + " has no number " + prefix + key);
		return value;
	}

	@Nullable
	private static Double parse(@Nullable ConfigNode node) {
		if (!(node instanceof ScalarNode scalar)) return null;
		try {
			double value = Double.parseDouble(scalar.value().trim());
			return Double.isFinite(value) ? value : null;
		} catch (NumberFormatException exception) {
			return null;
		}
	}

	private static String text(@Nullable ConfigNode node) {
		return node instanceof ScalarNode scalar ? scalar.value() : "";
	}

	/** 3 and not 3.0, 0.0002 and not 2.0E-4, at most 4 decimals. */
	static String plain(double value) {
		return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
	}

}
