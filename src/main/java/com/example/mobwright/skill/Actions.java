package com.example.mobwright.skill;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.config.TextColors;
import com.example.mobwright.link.MagicSpellsLink;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.network.PlayAnimationPayload;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * All the things a skill can do. To add a new one, add a line to the static block below:
 * its name, its main option (so "heal: 5" works as well as "heal: { amount: 5 }"), whether it needs a target,
 * and a method that reads its options and returns what to do.
 */
public final class Actions {
    @FunctionalInterface
    private interface Reader {
        /** Returns null if an option was wrong (the problem is already noted). */
        @Nullable
        Action read(ConfigNode options, GameLookup lookup);
    }

    /** @param needsTarget false if it makes sense to use the mob itself when no target is given */
    private record Type(String mainOption, boolean needsTarget, Reader reader) {}

    private static final Map<String, Type> TYPES = new LinkedHashMap<>();

    static {
        TYPES.put("damage", new Type("amount", true, Actions::damage));
        TYPES.put("heal", new Type("amount", true, Actions::heal));
        TYPES.put("ignite", new Type("seconds", true, Actions::ignite));
        TYPES.put("knockback", new Type("strength", true, Actions::knockback));
        TYPES.put("launch", new Type("strength", true, Actions::launch));
        TYPES.put("effect", new Type("id", true, Actions::effect));
        TYPES.put("message", new Type("text", true, Actions::message));
        TYPES.put("give", new Type("item", true, Actions::give));
        TYPES.put("command", new Type("run", true, Actions::command));
        TYPES.put("cast-spell", new Type("spell", true, Actions::castSpell));
        TYPES.put("summon", new Type("mob", false, Actions::summon));
        TYPES.put("particles", new Type("id", false, Actions::particles));
        TYPES.put("sound", new Type("id", false, Actions::sound));
        TYPES.put("explode", new Type("power", false, Actions::explode));
        TYPES.put("lightning", new Type("damage", false, Actions::lightning));
        TYPES.put("animation", new Type("name", false, Actions::animation));
    }

    /** Reads one line under {@code do:}. */
    @Nullable
    public static Skill.Step parseStep(ConfigNode node, GameLookup lookup, boolean skillHasTarget) {
        List<String> names = new ArrayList<>(TYPES.keySet());
        names.add("wait");

        if (!node.isMap()) {
            node.error("an action is written like '- heal: 5'. Available: " + String.join(", ", names));
            return null;
        }
        List<String> keys = new ArrayList<>(node.keys());
        keys.remove("target");
        if (keys.size() != 1) {
            node.error(keys.isEmpty() ? "the action here has no options, like 'heal: 5'"
                    : "each action needs its own '-', but this one has " + String.join(" and ", keys));
            return null;
        }
        String name = keys.get(0);
        ConfigNode body = node.get(name);
        ConfigNode targetNode = node.get("target");
        if (name.equals("wait")) {
            if (targetNode != null) node.error("wait doesn't have a target");
            ConfigNode options = body.asOptions("seconds");
            int ticks = Skill.ticks(options.requiredNumber("seconds", 0, 3600));
            options.finish();
            return new Skill.Step(null, null, ticks);
        }
        Type type = TYPES.get(name);
        if (type == null) {
            node.error("there is no action called '" + name + "'." + Suggest.closest(name, names)
                    + " Available: " + String.join(", ", names));
            return null;
        }

        Targeter target = targetNode == null ? null : Targeter.parse(targetNode);
        if (targetNode == null && !skillHasTarget) {
            if (type.needsTarget()) {
                node.error("who should '" + name + "' affect? Add a target to the skill, like target: attacker");
            }
            target = Targeter.SELF;
        }

        ConfigNode options = body.asOptions(type.mainOption());
        Action action = type.reader().read(options, lookup);
        options.finish();
        return action == null ? null : new Skill.Step(action, target, 0);
    }

    // ------------------------------------------------------------------ the actions

    private static Action damage(ConfigNode options, GameLookup lookup) {
        float amount = (float) options.requiredNumber("amount", 0, 100000);
        return (context, target) -> {
            // Normally something that was just hit can't be hurt again for half a second,
            // which would swallow the extra damage of a "when: attack" skill.
            target.invulnerableTime = 0;
            target.hurt(context.level().damageSources().mobAttack(context.mob()), amount);
        };
    }

    private static Action heal(ConfigNode options, GameLookup lookup) {
        float amount = (float) options.requiredNumber("amount", 0, 100000);
        return (context, target) -> target.heal(amount);
    }

    private static Action ignite(ConfigNode options, GameLookup lookup) {
        float seconds = (float) options.requiredNumber("seconds", 0, 3600);
        return (context, target) -> target.igniteForSeconds(seconds);
    }

    private static Action knockback(ConfigNode options, GameLookup lookup) {
        double strength = options.requiredNumber("strength", 0, 20);
        return (context, target) -> {
            if (target == context.mob()) return;
            target.knockback(strength, context.mob().getX() - target.getX(), context.mob().getZ() - target.getZ());
            target.hurtMarked = true; // tells players' games about the push
        };
    }

    private static Action launch(ConfigNode options, GameLookup lookup) {
        double strength = options.requiredNumber("strength", 0, 10);
        return (context, target) -> {
            target.setDeltaMovement(target.getDeltaMovement().add(0, strength, 0));
            target.hurtMarked = true;
        };
    }

    @Nullable
    private static Action effect(ConfigNode options, GameLookup lookup) {
        if (options.requiredText("id") == null) return null;
        Holder<MobEffect> effect = lookup.find(options.get("id"), BuiltInRegistries.MOB_EFFECT, "effect");
        int ticks = Skill.ticks(options.number("seconds", 5, 0, 86400));
        int level = options.integer("level", 1, 1, 255);
        boolean particles = options.bool("particles", true);
        return effect == null ? null : (context, target) ->
                target.addEffect(new MobEffectInstance(effect, ticks, level - 1, false, particles, true), context.mob());
    }

    @Nullable
    private static Action message(ConfigNode options, GameLookup lookup) {
        String text = options.requiredText("text");
        return text == null ? null : (context, target) -> {
            if (target instanceof Player player) {
                player.sendSystemMessage(TextColors.parse(text
                        .replace("{player}", player.getGameProfile().getName())
                        .replace("{mob}", context.mob().getDisplayName().getString())));
            }
        };
    }

    @Nullable
    private static Action give(ConfigNode options, GameLookup lookup) {
        ItemStack item = options.requiredText("item") == null ? null : lookup.item(options.get("item"));
        int amount = options.integer("amount", 1, 1, 6400);
        return item == null ? null : (context, target) -> {
            if (!(target instanceof Player player)) return;
            for (int left = amount; left > 0; left -= item.getMaxStackSize()) {
                // Lands at the player's feet if there's no room.
                ItemHandlerHelper.giveItemToPlayer(player, item.copyWithCount(Math.min(left, item.getMaxStackSize())));
            }
        };
    }

    /** Runs a command as the target (so @s is them), but with the rights of a command block. */
    @Nullable
    private static Action command(ConfigNode options, GameLookup lookup) {
        String command = options.requiredText("run");
        return command == null ? null : (context, target) -> {
            CommandSourceStack source = target.createCommandSourceStack().withPermission(2).withSuppressedOutput();
            context.level().getServer().getCommands().performPrefixedCommand(source, command
                    .replace("{player}", target.getScoreboardName()));
        };
    }

    @Nullable
    private static Action castSpell(ConfigNode options, GameLookup lookup) {
        String spell = options.requiredText("spell");
        float power = (float) options.number("power", 1, 0, 1000);
        if (spell == null) return null;
        if (!MagicSpellsLink.isAvailable()) {
            options.get("spell").warn("cast-spell does nothing without the MagicSpells mod");
        } else if (!MagicSpellsLink.hasSpell(spell)) {
            options.get("spell").warn("MagicSpells has no spell called '" + spell + "'." + Suggest.closest(spell, MagicSpellsLink.spellNames()));
        }
        return (context, target) -> MagicSpellsLink.cast(context.mob(), target, spell, power);
    }

    @Nullable
    private static Action summon(ConfigNode options, GameLookup lookup) {
        String mob = options.requiredText("mob");
        if (mob != null) lookup.addMobReference(options.get("mob"), mob);
        int amount = options.integer("amount", 1, 1, 50);
        double radius = options.number("radius", 2, 0, 32);
        // Keeps a forgotten boss from filling the world with helpers.
        int maxNearby = options.integer("max-nearby", 10, 1, 200);
        return mob == null ? null : (context, target) -> {
            int nearby = Mobs.countNearby(context.level(), mob, target.position(), 24);
            for (int i = nearby; i < Math.min(maxNearby, nearby + amount); i++) {
                Vec3 spot = Mobs.findRoom(context.level(), target.position(), radius, Mobs.sizeOf(mob));
                Mobs.spawnAny(context.level(), mob, spot, context.mob().getRandom().nextFloat() * 360);
            }
        };
    }

    @Nullable
    private static Action particles(ConfigNode options, GameLookup lookup) {
        if (options.requiredText("id") == null) return null;
        ParticleOptions particle = lookup.particle(options.get("id"));
        int amount = options.integer("amount", 20, 1, 1000);
        double spread = options.number("spread", 0.5, 0, 32);
        double speed = options.number("speed", 0.02, 0, 10);
        return particle == null ? null : (context, target) -> context.level().sendParticles(particle,
                target.getX(), target.getY(0.5), target.getZ(), amount, spread, spread, spread, speed);
    }

    @Nullable
    private static Action sound(ConfigNode options, GameLookup lookup) {
        if (options.requiredText("id") == null) return null;
        Holder<SoundEvent> sound = lookup.find(options.get("id"), BuiltInRegistries.SOUND_EVENT, "sound");
        float volume = (float) options.number("volume", 1, 0, 10);
        float pitch = (float) options.number("pitch", 1, 0.5, 2);
        return sound == null ? null : (context, target) -> context.level().playSound(null,
                target.getX(), target.getY(), target.getZ(), sound, context.mob().getSoundSource(), volume, pitch);
    }

    private static Action explode(ConfigNode options, GameLookup lookup) {
        float power = (float) options.requiredNumber("power", 0, 20);
        boolean fire = options.bool("fire", false);
        boolean breakBlocks = options.bool("break-blocks", false);
        // MOB respects the mobGriefing game rule.
        Level.ExplosionInteraction blocks = breakBlocks ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE;
        return (context, target) -> context.level().explode(context.mob(),
                target.getX(), target.getY(0.1), target.getZ(), power, fire, blocks);
    }

    private static Action lightning(ConfigNode options, GameLookup lookup) {
        boolean damage = options.bool("damage", true);
        return (context, target) -> {
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(context.level());
            if (bolt == null) return;
            bolt.moveTo(target.position());
            bolt.setVisualOnly(!damage);
            context.level().addFreshEntity(bolt);
        };
    }

    @Nullable
    private static Action animation(ConfigNode options, GameLookup lookup) {
        String name = options.requiredText("name");
        return name == null ? null : (context, target) -> PacketDistributor.sendToPlayersTrackingEntity(
                context.mob(), new PlayAnimationPayload(context.mob().getId(), name));
    }

    private Actions() {}
}
