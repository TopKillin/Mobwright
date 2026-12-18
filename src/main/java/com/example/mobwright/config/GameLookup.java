package com.example.mobwright.config;

import com.example.mobwright.model.ModelFiles;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.LevelStem;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Turns names from the mob files ("iron_axe", "minecraft:poison") into real game things. */
public final class GameLookup {
    /** The name of something from another file. Checked after all files are loaded, since it may be defined later. */
    public record Reference(ConfigNode node, String id) {}

    private final HolderLookup.Provider registries;
    private final List<Reference> mobReferences = new ArrayList<>();
    private final List<Reference> skillReferences = new ArrayList<>();
    private final List<Reference> factionReferences = new ArrayList<>();
    private final List<Reference> dropReferences = new ArrayList<>();
    private final Map<String, ItemStack> customItems;
    private final List<String> buildings;
    private final ModelFiles models;

    /**
     * @param customItems the items from config/mobwright/items. They can be used everywhere a normal item can
     * @param buildings   the names of the files in config/mobwright/buildings
     */
    public GameLookup(HolderLookup.Provider registries, Map<String, ItemStack> customItems, List<String> buildings, ModelFiles models) {
        this.registries = registries;
        this.customItems = customItems;
        this.buildings = buildings;
        this.models = models;
    }

    public ModelFiles models() { return models; }

    public List<Reference> mobReferences() { return mobReferences; }
    public List<Reference> skillReferences() { return skillReferences; }
    public List<Reference> factionReferences() { return factionReferences; }
    public List<Reference> dropReferences() { return dropReferences; }

    public void addMobReference(ConfigNode node, String id) { mobReferences.add(new Reference(node, id)); }

    /** Reads the custom or normal ids of one or more mobs. */
    public Set<String> mobIds(ConfigNode options, String key) {
        Set<String> ids = new HashSet<>();
        for (ConfigNode each : options.items(key)) {
            String id = each.asText();
            if (id == null) continue;
            addMobReference(each, id);
            ids.add(id);
        }
        return Set.copyOf(ids);
    }
    public void addSkillReference(ConfigNode node, String id) { skillReferences.add(new Reference(node, id)); }

    public void addFactionReference(ConfigNode node, String id) { factionReferences.add(new Reference(node, id)); }

    public void addDropReference(ConfigNode node, String id) { dropReferences.add(new Reference(node, id)); }

    /** Reads the {@code faction} option. Null if it isn't there. */
    @Nullable
    public String faction(ConfigNode options) {
        String id = options.text("faction", null);
        if (id != null) addFactionReference(options.get("faction"), id);
        return id;
    }

    /** Finds an entry in one of the game's registries, noting a problem on {@code node} if there's no such thing. */
    @Nullable
    public <T> Holder<T> find(@Nullable ConfigNode node, Registry<T> registry, String kind) {
        if (node == null) return null;
        String text = node.asText();
        return text == null ? null : find(node, text, registry, kind);
    }

    /** The same for a name that isn't the value of the node, for example because it's the option itself. */
    @Nullable
    public <T> Holder<T> find(ConfigNode node, String text, Registry<T> registry, String kind) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        if (id != null) {
            Optional<Holder.Reference<T>> found = registry.getHolder(ResourceKey.create(registry.key(), id));
            if (found.isPresent()) return found.get();
        }
        node.error("there is no " + kind + " called '" + text + "'." + closest(text, registry.keySet(), Set.of()));
        return null;
    }

    /** The same for things that come from data packs and so can be different in every world, like enchantments. */
    @Nullable
    public <T> Holder<T> findIn(ConfigNode node, String text, ResourceKey<Registry<T>> registry, String kind) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        HolderLookup.RegistryLookup<T> all = registries.lookupOrThrow(registry);
        Optional<Holder.Reference<T>> found = id == null ? Optional.empty() : all.get(ResourceKey.create(registry, id));
        if (found.isPresent()) return found.get();
        node.error("there is no " + kind + " called '" + text + "'."
                + closest(text, all.listElementIds().map(ResourceKey::location).toList(), Set.of()));
        return null;
    }

    /** Reads the {@code building} option. It may be made later, so if it isn't there yet that's only a warning. */
    @Nullable
    public String building(ConfigNode options) {
        String name = options.requiredText("building");
        if (name != null && !buildings.contains(name)) {
            options.get("building").warn("there is no building called '" + name + "' in config/mobwright/buildings yet." + Suggest.closest(name, buildings));
        }
        return name;
    }

    /** Reads one or more biomes: {@code plains}, or {@code "#is_forest"} for a whole group of them. */
    public Predicate<Holder<Biome>> biomes(ConfigNode options, String key) { return several(options, key, Registries.BIOME, "biome"); }

    /** Reads one or more structures: {@code village_plains}, or {@code "#village"} for a whole group of them. */
    public Predicate<Holder<net.minecraft.world.level.levelgen.structure.Structure>> structures(ConfigNode options, String key) {
        return several(options, key, Registries.STRUCTURE, "structure");
    }

    /** Reads one or more blocks: {@code stone}, or {@code "#logs"} for a whole group of them. */
    public Predicate<BlockState> blocks(ConfigNode options, String key) {
        Predicate<Holder<Block>> wanted = several(options, key, Registries.BLOCK, "block");
        return state -> wanted.test(state.getBlockHolder());
    }

    private <T> Predicate<Holder<T>> several(ConfigNode options, String key, ResourceKey<Registry<T>> registry, String kind) {
        List<Predicate<Holder<T>>> wanted = new ArrayList<>();
        for (ConfigNode node : options.items(key)) {
            String text = node.asText();
            if (text == null) continue;
            if (!text.startsWith("#")) {
                Holder<T> one = findIn(node, text, registry, kind);
                if (one != null) one.unwrapKey().ifPresent(found -> wanted.add(each -> each.is(found)));
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(text.substring(1));
            TagKey<T> tag = id == null ? null : TagKey.create(registry, id);
            HolderLookup.RegistryLookup<T> all = registries.lookupOrThrow(registry);
            if (tag != null && all.get(tag).isPresent()) {
                wanted.add(each -> each.is(tag));
            } else {
                node.error("there is no group of " + kind + "s called '" + text + "'." + Suggest.closest(text,
                        names(all.listTagIds().map(TagKey::location), text).stream().map(name -> "#" + name).toList()));
            }
        }
        return thing -> wanted.stream().anyMatch(each -> each.test(thing));
    }

    /** The full id of a world, like "minecraft:the_nether". */
    @Nullable
    public String world(ConfigNode node) {
        String text = node.asText();
        Holder<LevelStem> world = text == null ? null : findIn(node, text, Registries.LEVEL_STEM, "world");
        return world == null ? null : world.unwrapKey().orElseThrow().location().toString();
    }

    /**
     * " Did you mean 'x'?" for a name that doesn't exist. If it's something from another mod, the name of that mod was
     * probably forgotten: "arlong" instead of "thatmod:arlong".
     *
     * @param ours names from the user's own files that are fine too
     */
    public static String closest(String typed, Collection<ResourceLocation> ids, Collection<String> ours) {
        if (!typed.contains(":")) {
            for (ResourceLocation id : ids) {
                if (id.getPath().equals(typed)) return " Did you mean '" + id + "'?";
            }
        }
        List<String> known = new ArrayList<>(names(ids.stream(), typed));
        known.addAll(ours);
        return Suggest.closest(typed, known);
    }

    /** These ids, written the way the user wrote theirs (with or without "minecraft:"). */
    private static List<String> names(Stream<ResourceLocation> ids, String typed) {
        return ids
                .map(key -> key.getNamespace().equals("minecraft") && !typed.contains(":") ? key.getPath() : key.toString())
                .toList();
    }

    /** The id of a custom item, or a normal one written like in /give: {@code iron_axe} or {@code iron_axe[unbreakable={}]}. */
    @Nullable
    public ItemStack item(ConfigNode node) {
        String text = node.asText();
        return text == null ? null : item(node, text);
    }

    /** Like {@link #item(ConfigNode)}, but custom items don't count. */
    @Nullable
    public ItemStack normalItem(ConfigNode node) {
        String text = node.asText();
        if (text == null) return null;
        if (customItems.containsKey(text)) {
            node.error("'" + text + "' is a custom item. Start from a normal one, like diamond_sword");
            return null;
        }
        return item(node, text);
    }

    /** An item with how many in front of it, like {@code 3 bread}. Just {@code bread} is one. */
    @Nullable
    public ItemStack amountOfItem(ConfigNode node) {
        String text = node.asText();
        if (text == null) return null;
        String[] parts = text.matches("\\d{1,4} +.+") ? text.split(" +", 2) : new String[]{"1", text};
        ItemStack stack = item(node, parts[1]);
        if (stack == null) return null;
        int amount = Integer.parseInt(parts[0]);
        if (amount < 1 || amount > stack.getMaxStackSize()) {
            node.error("the amount of " + parts[1] + " must be between 1 and " + stack.getMaxStackSize());
            return null;
        }
        return stack.copyWithCount(amount);
    }

    @Nullable
    private ItemStack item(ConfigNode node, String text) {
        ItemStack custom = customItems.get(text);
        if (custom != null) return custom.copy();
        String plainId = text.split("\\[", 2)[0];
        ResourceLocation id = ResourceLocation.tryParse(plainId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            node.error("there is no item called '" + plainId + "'." + closest(plainId, BuiltInRegistries.ITEM.keySet(), customItems.keySet()));
            return null;
        }
        try {
            StringReader reader = new StringReader(text);
            ItemParser.ItemResult result = new ItemParser(registries).parse(reader);
            if (reader.canRead()) {
                node.error("there is extra text after the item: '" + reader.getRemaining() + "'");
                return null;
            }
            return new ItemStack(result.item(), 1, result.components());
        } catch (CommandSyntaxException e) {
            node.error("can't read this item: " + e.getMessage());
            return null;
        }
    }

    /** A particle written like in /particle: {@code flame} or {@code dust{color:[1.0,0.0,0.0],scale:1.0}}. */
    @Nullable
    public ParticleOptions particle(ConfigNode node) {
        String text = node.asText();
        if (text == null) return null;
        String name = text.split("\\{", 2)[0];
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null || !BuiltInRegistries.PARTICLE_TYPE.containsKey(id)) {
            node.error("there is no particle called '" + name + "'."
                    + closest(name, BuiltInRegistries.PARTICLE_TYPE.keySet(), Set.of()));
            return null;
        }
        try {
            return ParticleArgument.readParticle(new StringReader(text), registries);
        } catch (CommandSyntaxException e) {
            node.error("can't read this particle: " + e.getMessage());
            return null;
        }
    }
}
