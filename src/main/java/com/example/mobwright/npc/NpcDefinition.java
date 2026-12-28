package com.example.mobwright.npc;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.TextColors;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.model.ModelLook;
import com.example.mobwright.model.SkinFiles;
import com.example.mobwright.skill.Skill;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * One NPC from config/mobwright/npcs. The same NPC can stand in several places.
 *
 * @param title         a second line under the name, like "Fisherman"
 * @param skin          a file in config/mobwright/skins, or empty
 * @param playerSkin    the name of a player whose skin it wears, or empty
 * @param slim          true for the narrow arms of the "Alex" model
 * @param model         a Blockbench model instead of a skin
 * @param looksLike     another mob it looks like, or null
 * @param lookAtPlayers turns its head to whoever is near
 * @param wander        how many blocks it strolls away from its place. 0 stands still
 * @param canBeHurt     false: only commands can remove it
 * @param faction       whose side it's on, or null
 * @param role          its job, or null
 * @param keepDistance  how far it stays from who it fights, for casting spells. 0 walks up and hits
 * @param skills        what it does when something happens, just like a mob
 * @param rank          its rank in its faction, 1 (a foot soldier) to 5 (the leader). Mods like Worldwright use it
 */
public record NpcDefinition(String id, String file, Component name, @Nullable Component title,
                            String skin, String playerSkin, boolean slim, ModelLook model, @Nullable EntityType<?> looksLike, double scale,
                            Map<EquipmentSlot, ItemStack> equipment, boolean lookAtPlayers, int wander,
                            boolean canBeHurt, double health, @Nullable Dialog dialog,
                            @Nullable String faction, @Nullable Role role, int rank, int keepDistance, List<Skill> skills) {

    /** Reads one NPC. Problems are noted on the node, and then the result must not be used. */
    @Nullable
    public static NpcDefinition parse(String id, ConfigNode node, GameLookup lookup, SkinFiles skins) {
        if (!node.isMap()) {
            node.error("an NPC needs options under it, like 'name: Tom'");
            return null;
        }
        String title = node.text("title", null);
        String skin = node.text("skin", "");
        String playerSkin = node.text("player-skin", "");
        ModelLook model = ModelLook.parse(node, lookup);
        if (!skin.isEmpty() && !skins.has(skin)) {
            node.get("skin").warn("there is no " + skin + ".png in config/mobwright/skins, so it gets a normal skin");
        } else if (!skin.isEmpty() && !skins.isSquare(skin)) {
            node.get("skin").warn("this skin isn't square. Old 64x32 skins don't work, it should be 64x64");
        }
        if (!playerSkin.matches("[A-Za-z0-9_]{0,16}")) node.get("player-skin").error("'" + playerSkin + "' isn't a player name");

        Map<EquipmentSlot, ItemStack> equipment = MobDefinition.readEquipment(node, lookup);
        NpcDefinition npc = new NpcDefinition(id, node.file(), TextColors.parse(node.text("name", id)),
                title == null ? null : TextColors.parse(title), skin, playerSkin, node.bool("slim", false), model, readLooksLike(node.get("looks-like"), lookup),
                node.number("scale", 1, 0.1, 10), equipment == null ? Map.of() : equipment,
                node.bool("look-at-players", true), node.integer("wander", 0, 0, 64),
                node.bool("can-be-hurt", false), node.number("health", 20, 1, 1024),
                Dialog.parse(node.get("dialog"), lookup), lookup.faction(node), Role.parse(node.get("role"), lookup), node.integer("rank", 1, 1, 5), node.integer("keep-distance", 0, 0, 16),
                Skill.parseForNpc(node, lookup));
        node.finish();
        return npc;
    }

    @Nullable
    private static EntityType<?> readLooksLike(@Nullable ConfigNode node, GameLookup lookup) {
        Holder<EntityType<?>> found = node == null || node.asText() == null ? null : lookup.find(node, BuiltInRegistries.ENTITY_TYPE, "mob");
        if (found == null) return null;
        if (Disguise.isPossible(found.value())) return found.value();
        node.error("an NPC can't look like '" + node.asText() + "', because that isn't a mob");
        return null;
    }
}
