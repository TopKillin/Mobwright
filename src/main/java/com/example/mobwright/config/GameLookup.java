package com.example.mobwright.config;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Turns names from the mob files ("iron_axe", "minecraft:poison") into real game things. */
public final class GameLookup {
    /** A mob named by a summon action. Checked after all files are loaded, since it may be defined later. */
    public record MobReference(ConfigNode node, String id) {}

    private final HolderLookup.Provider registries;
    private final List<MobReference> mobReferences = new ArrayList<>();

    public GameLookup(HolderLookup.Provider registries) {
        this.registries = registries;
    }

    public List<MobReference> mobReferences() { return mobReferences; }

    public void addMobReference(ConfigNode node, String id) { mobReferences.add(new MobReference(node, id)); }

    /** Finds an entry in one of the game's registries, noting a problem on {@code node} if there's no such thing. */
    @Nullable
    public <T> Holder<T> find(@Nullable ConfigNode node, Registry<T> registry, String kind) {
        if (node == null) return null;
        String text = node.asText();
        if (text == null) return null;
        ResourceLocation id = ResourceLocation.tryParse(text);
        if (id != null) {
            Optional<Holder.Reference<T>> found = registry.getHolder(ResourceKey.create(registry.key(), id));
            if (found.isPresent()) return found.get();
        }
        node.error("there is no " + kind + " called '" + text + "'." + Suggest.closest(text, names(registry, text)));
        return null;
    }

    /** Everything in a registry, written the way the user wrote theirs (with or without "minecraft:"). */
    private static List<String> names(Registry<?> registry, String typed) {
        return registry.keySet().stream()
                .map(key -> key.getNamespace().equals("minecraft") && !typed.contains(":") ? key.getPath() : key.toString())
                .toList();
    }

    /** An item written like in /give: {@code iron_axe} or {@code iron_axe[unbreakable={}]}. */
    @Nullable
    public ItemStack item(ConfigNode node) {
        String text = node.asText();
        if (text == null) return null;
        String plainId = text.split("\\[", 2)[0];
        ResourceLocation id = ResourceLocation.tryParse(plainId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            node.error("there is no item called '" + plainId + "'."
                    + Suggest.closest(plainId, names(BuiltInRegistries.ITEM, plainId)));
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
                    + Suggest.closest(name, names(BuiltInRegistries.PARTICLE_TYPE, name)));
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
