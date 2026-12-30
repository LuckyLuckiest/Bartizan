package org.luckyraven.bartizan.configuration.parser;

import org.jetbrains.annotations.Nullable;
import org.luckyraven.keystone.persistence.config.ConfigNode;
import org.luckyraven.keystone.persistence.config.ConfigReport;
import org.luckyraven.keystone.persistence.config.MappingNode;
import org.luckyraven.keystone.persistence.config.NodeReader;
import org.luckyraven.keystone.persistence.config.ScalarNode;
import org.luckyraven.keystone.persistence.config.SequenceNode;
import org.luckyraven.keystone.persistence.config.Severity;
import org.luckyraven.bartizan.api.weapon.dto.EffectHook;
import org.luckyraven.bartizan.api.weapon.dto.EffectSpec;
import org.luckyraven.bartizan.api.weapon.dto.EffectsData;
import org.luckyraven.bartizan.effect.EffectRunner;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Parses a weapon's (or {@code settings.yml}'s {@code Default_Effects:}) {@code Effects:} section into an
 * {@link EffectsData} (weapons-roadmap.md gate {@code HA}, §1). Each child key is a hook name; an unknown hook, a
 * missing/unknown entry {@code Type}, is a {@link Severity#WARNING} — never an error — so an old or slightly
 * misspelled file keeps loading with that one entry skipped.
 */
public final class EffectsSectionParser {

	private static final Set<String> OLD_SHIPPED_SOUNDS = Set.of("ENTITY_ARROW_HIT_PLAYER 1.0 1.6",
	                                                             "ENTITY_PLAYER_ATTACK_CRIT 1.0 1.0",
	                                                             "ENTITY_GENERIC_EXPLODE 2.0 1.0");

	/** The flash at the muzzle that every weapon shows, unless it names effects of its own for a shot. */
	private static final EffectSpec MUZZLE_FLASH = buildMuzzleFlash();

	private EffectsSectionParser() {
	}

	private static EffectSpec buildMuzzleFlash() {
		Map<String, String> muzzleFlash = new LinkedHashMap<>();
		muzzleFlash.put("Particle", "SMOKE_NORMAL");
		muzzleFlash.put("Count", "6");
		muzzleFlash.put("Offset", "0.05 0.05 0.05");
		muzzleFlash.put("Speed", "0.02");
		muzzleFlash.put("At", "muzzle");
		return new EffectSpec("particle", muzzleFlash);
	}

	/**
	 * @param effectsSection the {@code Effects:} mapping reader, or {@code null} when the section is absent.
	 */
	public static EffectsData parse(@Nullable NodeReader effectsSection, ConfigReport report) {
		EffectsData data = EffectsData.empty();
		if (effectsSection == null) return data;

		for (String key : effectsSection.keys()) {
			Optional<EffectHook>  hookOptional = EffectHook.fromKey(key);
			NodeReader.NodeAccess access       = effectsSection.get(key);

			if (hookOptional.isEmpty()) {
				ConfigNode node = access.node();
				report.add(Severity.WARNING, node != null ? node.location() : effectsSection.mapping().location(),
				           childPath(effectsSection, key), "unknown effect hook '" + key + "'",
				           "effects.unknown_hook");
				continue;
			}

			List<MappingNode> entries = access.asList().ofMappings().orEmpty();
			List<EffectSpec>  specs   = new ArrayList<>(entries.size());

			for (MappingNode entryMapping : entries) {
				EffectSpec spec = parseEntry(entryMapping, report);
				if (spec != null) specs.add(spec);
			}

			if (!specs.isEmpty()) data.put(hookOptional.get(), specs);
		}

		return data;
	}

	/**
	 * The {@code Default_Effects:} of {@code settings.yml}. Before 0.7.7 it shipped three sounds; an untouched copy of them
	 * must not silence {@code sounds.yml}. A sound the owner chose stays.
	 */
	public static EffectsData parseDefaults(NodeReader section, ConfigReport report) {
		EffectsData data = parse(section, report);
		for (EffectHook hook : List.of(EffectHook.ON_CRITICAL, EffectHook.ON_EXPLODE)) {
			data.put(hook, data.forHook(hook).stream().filter(spec -> !isOldShippedSound(spec)).toList());
		}
		return data;
	}

	private static boolean isOldShippedSound(EffectSpec spec) {
		return spec.type().equals("sound") && OLD_SHIPPED_SOUNDS.contains(
				spec.arg("Sound") + " " + spec.arg("Volume") + " " + spec.arg("Pitch"));
	}

	/**
	 * What {@code settings.yml} ships under {@code Default_Effects:}, for a file from before that section: Keystone never
	 * adds a missing section to a file. The sounds stand in {@code sounds.yml}.
	 */
	public static EffectsData builtInDefaults() {
		EffectsData data = EffectsData.empty();

		data.put(EffectHook.ON_SHOOT, List.of(MUZZLE_FLASH));

		Map<String, String> deny = new LinkedHashMap<>();
		deny.put("Text", "&c%deny_reason%");
		deny.put("Target", "source");
		data.put(EffectHook.ON_DENY, List.of(new EffectSpec("action_bar", deny)));

		return data;
	}

	@Nullable
	private static EffectSpec parseEntry(MappingNode entryMapping, ConfigReport report) {
		ConfigNode typeNode  = entryMapping.get("Type");
		String     typeValue = typeNode instanceof ScalarNode scalar ? scalar.value() : null;

		if (typeValue == null || typeValue.isBlank()) {
			report.add(Severity.WARNING, entryMapping.location(), entryMapping.path(),
			           "effect entry missing 'Type'", "effects.missing_type");
			return null;
		}

		String normalizedType = typeValue.trim().toLowerCase(Locale.ROOT);
		if (!EffectRunner.TYPES.contains(normalizedType)) {
			report.add(Severity.WARNING, entryMapping.location(), entryMapping.path(),
			           "unknown effect type '" + typeValue + "'", "effects.unknown_type");
			return null;
		}

		Map<String, String> args = new LinkedHashMap<>();
		for (Map.Entry<String, ConfigNode> entry : entryMapping.entries().entrySet()) {
			if (entry.getKey().equalsIgnoreCase("Type")) continue;

			String value = nodeToArgString(entry.getValue());
			if (value != null) args.put(entry.getKey(), value);
		}

		return new EffectSpec(normalizedType, args);
	}

	/**
	 * Flattens a scalar node to its raw text; a sequence node to its elements joined with single spaces. Any other
	 * node shape (a nested mapping) is skipped.
	 */
	@Nullable
	private static String nodeToArgString(ConfigNode node) {
		if (node instanceof ScalarNode scalar) return scalar.value();
		if (node instanceof SequenceNode seq) {
			return seq.items().stream()
			          .map(EffectsSectionParser::nodeToArgString)
			          .filter(Objects::nonNull)
			          .collect(Collectors.joining(" "));
		}
		return null;
	}

	private static String childPath(NodeReader parent, String key) {
		String parentPath = parent.mapping().path();
		return parentPath == null || parentPath.isEmpty() ? key : parentPath + "." + key;
	}

}
