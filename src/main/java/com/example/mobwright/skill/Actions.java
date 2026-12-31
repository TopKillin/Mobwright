package com.example.mobwright.skill;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.config.Placeholders;
import com.example.mobwright.config.TextColors;
import com.example.mobwright.effect.EffectEntity;
import com.example.mobwright.effect.EffectLook;
import com.example.mobwright.faction.Faction;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.item.CustomItems;
import com.example.mobwright.link.MagicSpellsLink;
import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.MobData;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.mob.Threat;
import com.example.mobwright.model.Bones;
import com.example.mobwright.network.PlayAnimationPayload;
import com.example.mobwright.stealth.Stealth;
import com.example.mobwright.work.BuildTask;
import com.example.mobwright.work.TaskBoard;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;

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

    @FunctionalInterface
    private interface MobReader {
        @Nullable
        Action.OnMob read(ConfigNode options, GameLookup lookup);
    }

    private enum Needs {
        /** It makes no sense without a target. */
        TARGET,
        /** Happens to the mob itself when no target is given. */
        TARGET_OR_SELF,
        /** Always about the mob itself. Happens once, no matter how many targets the skill has. */
        NOTHING
    }

    private record Type(String mainOption, Needs needs, Reader reader) {}

    private static final Map<String, Type> TYPES = new LinkedHashMap<>();

    static {
        // Only for mobs and players.
        onMob("damage", "amount", Needs.TARGET, Actions::damage);
        onMob("heal", "amount", Needs.TARGET, Actions::heal);
        onMob("ignite", "seconds", Needs.TARGET, Actions::ignite);
        onMob("knockback", "strength", Needs.TARGET, Actions::knockback);
        onMob("launch", "strength", Needs.TARGET, Actions::launch);
        onMob("pull", "strength", Needs.TARGET, Actions::pull);
        onMob("effect", "id", Needs.TARGET, Actions::effect);
        onMob("remove-effect", "id", Needs.TARGET_OR_SELF, Actions::removeEffect);
        onMob("message", "text", Needs.TARGET, Actions::message);
        onMob("title", "text", Needs.TARGET, Actions::title);
        onMob("give", "item", Needs.TARGET, Actions::give);
        onMob("take", "item", Needs.TARGET_OR_SELF, Actions::take);
        onMob("command", "run", Needs.TARGET, Actions::command);
        onMob("cast-spell", "spell", Needs.TARGET, Actions::castSpell);
        onMob("reputation", "amount", Needs.TARGET, Actions::reputation);
        onMob("threat", "amount", Needs.TARGET, Actions::threat);
        onMob("aura", "seconds", Needs.TARGET_OR_SELF, Actions::aura);
        onMob("invulnerable", "seconds", Needs.TARGET_OR_SELF, Actions::invulnerable);
        onMob("stats", "stats", Needs.TARGET_OR_SELF, Actions::stats);
        onMob("equip", "equip", Needs.TARGET_OR_SELF, Actions::equip);
        onMob("vanish", "particles", Needs.TARGET_OR_SELF, Actions::vanish);
        onMob("hide", "seconds", Needs.TARGET_OR_SELF, Actions::hide);
        // Also for places.
        TYPES.put("projectile", new Type("particle", Needs.TARGET_OR_SELF, Actions::projectile));
        TYPES.put("leap", new Type("strength", Needs.TARGET, Actions::leap));
        TYPES.put("teleport", new Type("where", Needs.TARGET, Actions::teleport));
        TYPES.put("summon", new Type("mob", Needs.TARGET_OR_SELF, Actions::summon));
        TYPES.put("particles", new Type("id", Needs.TARGET_OR_SELF, Actions::particles));
        TYPES.put("show-model", new Type("model", Needs.TARGET_OR_SELF, Actions::showModel));
        TYPES.put("sound", new Type("id", Needs.TARGET_OR_SELF, Actions::sound));
        TYPES.put("explode", new Type("power", Needs.TARGET_OR_SELF, Actions::explode));
        TYPES.put("lightning", new Type("damage", Needs.TARGET_OR_SELF, Actions::lightning));
        TYPES.put("skill", new Type("id", Needs.TARGET_OR_SELF, Actions::skill));
        TYPES.put("random-skill", new Type("ids", Needs.TARGET_OR_SELF, Actions::randomSkill));
        TYPES.put("noise", new Type("loudness", Needs.TARGET_OR_SELF, Actions::noise));
        TYPES.put("build", new Type("building", Needs.TARGET_OR_SELF, Actions::build));
        // About the mob itself.
        TYPES.put("animation", new Type("name", Needs.NOTHING, Actions::animation));
        TYPES.put("phase", new Type("name", Needs.NOTHING, Actions::phase));
        TYPES.put("signal", new Type("name", Needs.NOTHING, Actions::signal));
    }

    /** Everything that can be written under "do". */
    public static List<String> names() {
        List<String> names = new ArrayList<>(TYPES.keySet());
        names.add("wait");
        return names;
    }

    private static void onMob(String name, String mainOption, Needs needs, MobReader reader) {
        TYPES.put(name, new Type(mainOption, needs, (options, lookup) -> {
            Action.OnMob action = reader.read(options, lookup);
            return action == null ? null : (context, target) -> {
                if (target.entity() != null) action.run(context, target.entity());
            };
        }));
    }

    /** Reads a list of lines like those under {@code do:}. */
    public static List<Skill.Step> parseSteps(ConfigNode options, String key, GameLookup lookup, boolean hasTarget) {
        List<Skill.Step> steps = new ArrayList<>();
        for (ConfigNode line : options.items(key)) {
            Skill.Step step = parseStep(line, lookup, hasTarget);
            if (step != null) steps.add(step);
        }
        return List.copyOf(steps);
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
        if (type.needs() == Needs.NOTHING) {
            if (targetNode != null) node.warn("'" + name + "' is always about the mob itself, so the target does nothing");
            target = Targeter.SELF;
        } else if (targetNode == null && !skillHasTarget) {
            if (type.needs() == Needs.TARGET) {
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

    private static Action.OnMob damage(ConfigNode options, GameLookup lookup) {
        float amount = (float) options.requiredNumber("amount", 0, 100000);
        return (context, target) -> {
            // Normally something that was just hit can't be hurt again for half a second,
            // which would swallow the extra damage of a "when: attack" skill.
            target.invulnerableTime = 0;
            if (context.user() instanceof Player && target != context.user()) context.user().setLastHurtMob(target); // so its minions help
            target.hurt(context.user() instanceof Player player ? context.level().damageSources().playerAttack(player)
                    : context.level().damageSources().mobAttack(context.user()), amount);
        };
    }

    private static Action.OnMob heal(ConfigNode options, GameLookup lookup) {
        float amount = (float) options.requiredNumber("amount", 0, 100000);
        return (context, target) -> target.heal(amount);
    }

    private static Action.OnMob ignite(ConfigNode options, GameLookup lookup) {
        float seconds = (float) options.requiredNumber("seconds", 0, 3600);
        return (context, target) -> target.igniteForSeconds(seconds);
    }

    private static Action.OnMob knockback(ConfigNode options, GameLookup lookup) {
        double strength = options.requiredNumber("strength", 0, 20);
        return (context, target) -> {
            if (target == context.user()) return;
            target.knockback(strength, context.user().getX() - target.getX(), context.user().getZ() - target.getZ());
            target.hurtMarked = true; // tells players' games about the push
        };
    }

    private static Action.OnMob launch(ConfigNode options, GameLookup lookup) {
        double strength = options.requiredNumber("strength", 0, 10);
        return (context, target) -> {
            target.setDeltaMovement(target.getDeltaMovement().add(0, strength, 0));
            target.hurtMarked = true;
        };
    }

    @Nullable
    private static Action.OnMob effect(ConfigNode options, GameLookup lookup) {
        if (options.requiredText("id") == null) return null;
        Holder<MobEffect> effect = lookup.find(options.get("id"), BuiltInRegistries.MOB_EFFECT, "effect");
        int ticks = Skill.ticks(options.number("seconds", 5, 0, 86400));
        int level = options.integer("level", 1, 1, 255);
        boolean particles = options.bool("particles", true);
        return effect == null ? null : (context, target) ->
                target.addEffect(new MobEffectInstance(effect, ticks, level - 1, false, particles, true), context.user());
    }

    /** The target of a text is whoever is on the other side, or else the reader. */
    private static String fill(String text, SkillContext context, LivingEntity reader) {
        return Placeholders.fill(text, reader, context.user(), context.other() == null ? reader : context.other());
    }

    @Nullable
    private static Action.OnMob message(ConfigNode options, GameLookup lookup) {
        String text = options.requiredText("text");
        Placeholders.check(options.get("text"));
        return text == null ? null : (context, target) -> {
            if (target instanceof Player player) {
                player.sendSystemMessage(TextColors.parse(fill(text, context, player)
                        .replace("{player}", player.getGameProfile().getName())
                        .replace("{mob}", context.user().getDisplayName().getString())
                        .replace("{level}", String.valueOf(Condition.levelOf(context.user())))));
            }
        };
    }

    @Nullable
    private static Action.OnMob give(ConfigNode options, GameLookup lookup) {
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

    /** The opposite of give. An item can use itself up this way. */
    @Nullable
    private static Action.OnMob take(ConfigNode options, GameLookup lookup) {
        ItemStack item = options.requiredText("item") == null ? null : lookup.item(options.get("item"));
        int amount = options.integer("amount", 1, 1, 6400);
        return item == null ? null : (context, target) -> {
            if (!(target instanceof Player player) || player.hasInfiniteMaterials()) return;
            player.getInventory().clearOrCountMatchingItems(CustomItems.like(item), amount, player.inventoryMenu.getCraftSlots());
            player.containerMenu.broadcastChanges();
        };
    }

    /** Runs a command as the target (so @s is them), but with the rights of a command block. */
    @Nullable
    private static Action.OnMob command(ConfigNode options, GameLookup lookup) {
        String command = options.requiredText("run");
        Placeholders.check(options.get("run"));
        return command == null ? null : (context, target) -> {
            CommandSourceStack source = target.createCommandSourceStack().withPermission(2).withSuppressedOutput();
            context.level().getServer().getCommands().performPrefixedCommand(source, Placeholders.fillCommand(command, target, context.user())
                    .replace("{player}", target.getScoreboardName()));
        };
    }

    @Nullable
    private static Action.OnMob castSpell(ConfigNode options, GameLookup lookup) {
        String spell = options.requiredText("spell");
        float power = (float) options.number("power", 1, 0, 1000);
        if (spell == null) return null;
        if (!MagicSpellsLink.isAvailable()) {
            options.get("spell").warn("cast-spell does nothing without the Spellwright mod");
        } else if (!MagicSpellsLink.hasSpell(spell)) {
            options.get("spell").warn("Spellwright has no spell called '" + spell + "'." + Suggest.closest(spell, MagicSpellsLink.spellNames()));
        }
        return (context, target) -> MagicSpellsLink.cast(context.user(), target, spell, power);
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
                Mob minion = Mobs.spawnAny(context.level(), mob, spot, context.user().getRandom().nextFloat() * 360);
                if (minion == null) continue;
                Minions.setMaster(minion, context.user());
                LivingEntity opponent = Minions.opponentOf(context.user());
                if (opponent != null) minion.setTarget(opponent);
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
        String bone = options.text("bone", null);
        return particle == null ? null : (context, target) -> {
            Vec3 where = bone != null && target.entity() != null ? Bones.position(target.entity(), bone) : target.middle();
            context.level().sendParticles(particle, where.x, where.y, where.z, amount, spread, spread, spread, speed);
        };
    }

    @Nullable
    private static Action sound(ConfigNode options, GameLookup lookup) {
        if (options.requiredText("id") == null) return null;
        Holder<SoundEvent> sound = lookup.find(options.get("id"), BuiltInRegistries.SOUND_EVENT, "sound");
        float volume = (float) options.number("volume", 1, 0, 10);
        float pitch = (float) options.number("pitch", 1, 0.5, 2);
        return sound == null ? null : (context, target) -> context.level().playSound(null,
                target.position().x, target.position().y, target.position().z, sound, context.user().getSoundSource(), volume, pitch);
    }

    private static Action explode(ConfigNode options, GameLookup lookup) {
        float power = (float) options.requiredNumber("power", 0, 20);
        boolean fire = options.bool("fire", false);
        boolean breakBlocks = options.bool("break-blocks", false);
        // MOB respects the mobGriefing game rule.
        Level.ExplosionInteraction blocks = breakBlocks ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE;
        return (context, target) -> context.level().explode(context.user(),
                target.position().x, target.position().y + 0.1, target.position().z, power, fire, blocks);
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

    /** Puts a building on the task board. Builders who live nearby make it. */
    @Nullable
    private static Action build(ConfigNode options, GameLookup lookup) {
        String building = lookup.building(options);
        int turn = options.integer("turn", 0, 0, 270);
        boolean materials = options.bool("materials", true);
        if (turn % 90 != 0) options.get("turn").error("it can be turned by 0, 90, 180 or 270 degrees");
        return building == null ? null : (context, target) -> {
            BuildTask task = new BuildTask(building, BlockPos.containing(target.position()).below(), BuildTask.turn(turn), materials);
            if (task.box() == null) return;
            TaskBoard.of(context.level()).add(task);
            task.showOutline(context.level());
        };
    }

    @Nullable
    private static Action animation(ConfigNode options, GameLookup lookup) {
        String name = options.requiredText("name");
        return name == null ? null : (context, target) -> {
            if (context.user() instanceof Mob mob) PlayAnimationPayload.send(mob, name);
        };
    }

    /** Towards the mob. */
    private static Action.OnMob pull(ConfigNode options, GameLookup lookup) {
        double strength = options.requiredNumber("strength", 0, 10);
        return (context, target) -> {
            Vec3 way = context.user().position().subtract(target.position());
            if (target == context.user() || way.lengthSqr() < 1) return;
            target.setDeltaMovement(way.normalize().scale(strength).add(0, 0.15, 0));
            target.hurtMarked = true;
        };
    }

    @Nullable
    private static Action.OnMob removeEffect(ConfigNode options, GameLookup lookup) {
        String id = options.requiredText("id");
        if (id == null) return null;
        if (id.equals("all")) return (context, target) -> target.removeAllEffects();
        Holder<MobEffect> effect = lookup.find(options.get("id"), BuiltInRegistries.MOB_EFFECT, "effect");
        return effect == null ? null : (context, target) -> target.removeEffect(effect);
    }

    /** Big text in the middle of the screen. */
    @Nullable
    private static Action.OnMob title(ConfigNode options, GameLookup lookup) {
        String text = options.requiredText("text");
        String subtitle = options.text("subtitle", "");
        Placeholders.check(options.get("text"));
        Placeholders.check(options.get("subtitle"));
        int ticks = Skill.ticks(options.number("seconds", 3, 0.1, 60));
        return text == null ? null : (context, target) -> {
            if (!(target instanceof ServerPlayer player)) return;
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, ticks, 10));
            player.connection.send(new ClientboundSetSubtitleTextPacket(TextColors.parse(fill(subtitle, context, player))));
            player.connection.send(new ClientboundSetTitleTextPacket(TextColors.parse(fill(text, context, player))));
        };
    }

    /** With the mob's own faction, unless another one is given. */
    private static Action.OnMob reputation(ConfigNode options, GameLookup lookup) {
        int amount = (int) options.requiredNumber("amount", -200, 200);
        String id = lookup.faction(options);
        return (context, target) -> {
            Faction faction = id == null ? Factions.of(context.user()) : Mobs.factions().get(id);
            if (faction != null && target instanceof ServerPlayer player) Factions.change(player, faction, amount);
        };
    }

    private static Action.OnMob threat(ConfigNode options, GameLookup lookup) {
        double amount = options.requiredNumber("amount", -100000, 100000);
        return (context, target) -> {
            if (context.user() instanceof Mob mob) Threat.add(mob, target, amount);
            else if (target instanceof Mob mob) Threat.add(mob, context.user(), amount); // a player's taunt
        };
    }

    private static Action.OnMob aura(ConfigNode options, GameLookup lookup) {
        int ticks = Skill.ticks(options.requiredNumber("seconds", 0.05, 86400));
        int every = Skill.ticks(options.number("every", 1, 0.05, 86400));
        Auras.Kind kind = new Auras.Kind(ticks, every, parseSteps(options, "do", lookup, true), parseSteps(options, "end", lookup, true));
        if (kind.steps().isEmpty() && kind.end().isEmpty()) options.error("this aura does nothing. Add actions under 'do:'");
        return (context, target) -> Auras.start(context, kind, target);
    }

    /** A smoke bomb: mobs with senses lose a player. */
    private static Action.OnMob hide(ConfigNode options, GameLookup lookup) {
        int ticks = Skill.ticks(options.requiredNumber("seconds", 0.05, 3600));
        return (context, target) -> {
            if (target instanceof Player player) Stealth.hide(player, ticks);
        };
    }

    /** A distraction. It doesn't make anyone suspicious of whoever made it. */
    private static Action noise(ConfigNode options, GameLookup lookup) {
        double loudness = options.requiredNumber("loudness", 0.05, 10);
        return (context, target) -> Stealth.noise(context.level(), target.position(), loudness, null);
    }

    private static Action.OnMob invulnerable(ConfigNode options, GameLookup lookup) {
        int ticks = Skill.ticks(options.requiredNumber("seconds", 0, 86400));
        // Resistance 5 takes away 100% of the damage. Only /kill and the void get through.
        return (context, target) -> target.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, ticks, 4, false, false, false));
    }

    /** Changes a mob for the rest of its life, for example when a boss gets angry. */
    private static Action.OnMob stats(ConfigNode options, GameLookup lookup) {
        Map<Holder<Attribute>, Double> stats = MobDefinition.readStats(options);
        return (context, target) -> {
            if (!(target instanceof Mob mob)) return;
            stats.forEach((attribute, value) -> {
                AttributeInstance instance = mob.getAttribute(attribute);
                if (instance != null) instance.setBaseValue(value);
            });
        };
    }

    private static Action.OnMob equip(ConfigNode options, GameLookup lookup) {
        Map<EquipmentSlot, ItemStack> gear = MobDefinition.readGear(options, lookup);
        return (context, target) -> {
            if (target instanceof Mob mob) gear.forEach((slot, item) -> mob.setItemSlot(slot, item.copy()));
        };
    }

    /** Takes a mob out of the world, without drops. */
    private static Action.OnMob vanish(ConfigNode options, GameLookup lookup) {
        boolean particles = options.bool("particles", true);
        return (context, target) -> {
            if (!(target instanceof Mob mob)) return;
            if (particles) {
                context.level().sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY(0.5), mob.getZ(), 20,
                        mob.getBbWidth() / 2, mob.getBbHeight() / 4, mob.getBbWidth() / 2, 0.02);
            }
            mob.discard();
        };
    }

    @Nullable
    private static Action projectile(ConfigNode options, GameLookup lookup) {
        boolean hasLook = options.has("model") || options.has("item");
        EffectLook look = EffectLook.parse(options, lookup, true);
        // With a model the particles are only its trail, so it can do without.
        boolean hasParticle = options.has("particle") || !hasLook && options.requiredText("particle") != null;
        ParticleOptions particle = hasParticle ? lookup.particle(options.get("particle")) : null;
        Projectiles.Kind kind = new Projectiles.Kind(particle, look, options.number("speed", 16, 0.5, 100) / 20, options.number("range", 24, 1, 128),
                options.number("size", 0.4, 0, 8), options.number("gravity", 0, 0, 1), options.number("homing", 0, 0, 1),
                options.bool("pierce", false), options.text("bone", null), parseSteps(options, "hit", lookup, true), parseSteps(options, "end", lookup, true));
        int amount = options.integer("amount", 1, 1, 64);
        double spread = options.number("spread", 10, 0, 360);
        if (kind.hit().isEmpty() && kind.end().isEmpty()) options.error("what does it do? Add actions under 'hit:' or 'end:'");
        return particle == null && look == null ? null : (context, target) -> Projectiles.shoot(context, kind, target, amount, spread);
    }

    /** Shows a model or item for a while. */
    @Nullable
    private static Action showModel(ConfigNode options, GameLookup lookup) {
        EffectLook look = EffectLook.parse(options, lookup, false);
        if (!options.has("model") && !options.has("item")) options.error("what should it show? Add 'model:' or 'item:'");
        int ticks = Skill.ticks(options.number("seconds", 2, 0.05, 3600));
        double height = options.number("height", 0, -16, 16);
        boolean follow = options.bool("follow", false);
        return look == null ? null : (context, target) -> EffectEntity.show(context.level(), look, target.position(), context.user().getYRot(), ticks,
                follow ? target.entity() : null, height);
    }

    /** The mob jumps towards the target. */
    private static Action leap(ConfigNode options, GameLookup lookup) {
        double strength = options.requiredNumber("strength", 0, 5);
        double height = options.number("height", 0.4, 0, 3);
        return (context, target) -> {
            Vec3 way = target.position().subtract(context.user().position()).multiply(1, 0, 1);
            context.user().setDeltaMovement(way.normalize().scale(strength).add(0, height, 0));
            context.user().hasImpulse = true;
            context.user().hurtMarked = true; // players move themselves, so their game has to know
        };
    }

    /** The mob appears at the target. */
    private static Action teleport(ConfigNode options, GameLookup lookup) {
        String where = options.text("where", "near");
        List<String> choices = List.of("near", "behind", "at");
        if (!choices.contains(where)) options.get("where").error("where must be near, behind or at." + Suggest.closest(where, choices));
        return (context, target) -> {
            LivingEntity mob = context.user();
            if (target.entity() == mob) return;
            Vec3 spot = target.position();
            if (where.equals("near")) {
                spot = Mobs.findRoom(context.level(), spot, 3, mob.getDimensions(mob.getPose()));
            } else if (where.equals("behind") && target.entity() != null) {
                Vec3 behind = spot.subtract(Vec3.directionFromRotation(0, target.entity().getYHeadRot()).scale(1.5 + mob.getBbWidth() / 2));
                boolean free = context.level().noCollision(mob, mob.getDimensions(mob.getPose()).makeBoundingBox(behind).deflate(0.01));
                spot = free ? behind : Mobs.findRoom(context.level(), spot, 2, mob.getDimensions(mob.getPose()));
            }
            if (mob instanceof Mob walker) walker.getNavigation().stop();
            mob.teleportTo(spot.x, spot.y, spot.z);
            if (target.entity() != null) mob.lookAt(EntityAnchorArgument.Anchor.EYES, target.entity().getEyePosition());
        };
    }

    /** Uses a skill from the skills folder. */
    @Nullable
    private static Action skill(ConfigNode options, GameLookup lookup) {
        String id = options.requiredText("id");
        if (id == null) return null;
        lookup.addSkillReference(options.get("id"), id);
        return (Action.OnAll) (context, targets) -> SkillRunner.use(context, id, targets);
    }

    /** Uses one of several skills from the skills folder. */
    @Nullable
    private static Action randomSkill(ConfigNode options, GameLookup lookup) {
        List<String> ids = new ArrayList<>();
        for (ConfigNode each : options.items("ids")) {
            String id = each.asText();
            if (id == null) continue;
            lookup.addSkillReference(each, id);
            ids.add(id);
        }
        if (ids.isEmpty()) options.error("which skills? Write it like - random-skill: [slam, fire_ring]");
        return ids.isEmpty() ? null : (Action.OnAll) (context, targets) ->
                SkillRunner.use(context, ids.get(context.user().getRandom().nextInt(ids.size())), targets);
    }

    @Nullable
    private static Action phase(ConfigNode options, GameLookup lookup) {
        String name = options.requiredText("name");
        return name == null ? null : (context, target) -> {
            MobData data = Mobs.memoryOf(context.user());
            if (data != null) data.setPhase(name);
        };
    }

    /** Tells custom mobs nearby. Those with a skill that waits for this signal react. */
    @Nullable
    private static Action signal(ConfigNode options, GameLookup lookup) {
        String name = options.requiredText("name");
        double range = options.number("range", 16, 1, 128);
        return name == null ? null : (context, target) -> {
            for (Mob other : context.level().getEntitiesOfClass(Mob.class, context.user().getBoundingBox().inflate(range))) {
                if (other != context.user()) SkillRunner.signal(other, name, context.user());
            }
        };
    }

    private Actions() {}
}
