package com.example.mobwright.skill;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.Suggest;
import com.example.mobwright.faction.Factions;
import com.example.mobwright.mob.Minions;
import com.example.mobwright.mob.Threat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiPredicate;
import java.util.function.DoubleFunction;

/**
 * Picks who or what a skill affects. To add a new one, add a line to the static block below. Those in PLAIN are written
 * as just a name, those in WITH_RANGE need a number of blocks, like {@code players-within: 6}.
 */
@FunctionalInterface
public interface Targeter {
    List<Target> find(SkillContext context);

    Targeter SELF = context -> List.of(Target.of(context.mob()));

    /** In a class of its own, because an interface can't have private fields. */
    final class Types {
        private static final Map<String, Targeter> PLAIN = new LinkedHashMap<>();
        private static final Map<String, DoubleFunction<Targeter>> WITH_RANGE = new LinkedHashMap<>();

        static {
            PLAIN.put("self", SELF);
            // Whoever hurt the mob: the one from this event, or else the last one who did.
            PLAIN.put("attacker", context -> {
                boolean known = context.trigger() == Trigger.HURT || context.trigger() == Trigger.DEATH;
                return only(known ? context.other() : context.mob().getLastHurtByMob());
            });
            // Whoever the mob is fighting: the one it just hit, or else the one it's chasing.
            PLAIN.put("target", context -> only(targetOf(context)));
            // The other one in the event, whatever it was: the one it killed, who clicked it, who sent the signal.
            PLAIN.put("other", context -> only(context.other()));
            PLAIN.put("nearest-player", context -> only(context.level().getNearestPlayer(context.mob().getX(), context.mob().getY(),
                    context.mob().getZ(), 64, player -> player.isAlive() && !player.isSpectator())));
            PLAIN.put("top-threat", context -> only(Threat.top(context.mob())));
            PLAIN.put("everyone-fighting", context -> all(Threat.everyone(context.mob())));
            PLAIN.put("minions", context -> all(Minions.of(context.mob())));
            PLAIN.put("master", context -> only(Minions.masterOf(context.mob())));

            WITH_RANGE.put("players-within", blocks -> within(blocks, (mob, other) -> other instanceof Player));
            WITH_RANGE.put("mobs-within", blocks -> within(blocks, (mob, other) -> other instanceof Mob));
            WITH_RANGE.put("all-within", blocks -> within(blocks, (mob, other) -> true));
            WITH_RANGE.put("allies-within", blocks -> within(blocks, Targeter::areAllies));
            WITH_RANGE.put("enemies-within", blocks -> within(blocks, Targeter::areEnemies));
            WITH_RANGE.put("in-front", blocks -> within(blocks, (mob, other) -> {
                Vec3 ahead = Vec3.directionFromRotation(0, mob.getYHeadRot());
                Vec3 there = other.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
                return ahead.dot(there) > 0.6; // about 50 degrees to both sides
            }));
            WITH_RANGE.put("ahead", blocks -> context -> {
                Vec3 spot = context.mob().position().add(Vec3.directionFromRotation(0, context.mob().getYHeadRot()).scale(blocks));
                return List.of(Target.at(onGround(context.level(), spot)));
            });
        }

        private Types() {}
    }

    /** Whoever this mob is fighting, or null. */
    @Nullable
    static LivingEntity targetOf(SkillContext context) {
        boolean known = context.trigger() == Trigger.ATTACK || context.trigger() == Trigger.FIGHT;
        return known ? context.other() : context.mob().getTarget();
    }

    static boolean areAllies(Mob mob, LivingEntity other) {
        return Factions.sameFaction(mob, other) || Minions.sameSide(mob, other);
    }

    private static boolean areEnemies(Mob mob, LivingEntity other) {
        return !areAllies(mob, other)
                && (other == mob.getTarget() || Factions.isHostile(mob, other) || Threat.everyone(mob).contains(other));
    }

    static Targeter playersWithin(double blocks) { return Types.WITH_RANGE.get("players-within").apply(blocks); }

    /** Everyone near the mob, except the mob itself. */
    private static Targeter within(double blocks, BiPredicate<Mob, LivingEntity> wanted) {
        return context -> all(context.level().getEntitiesOfClass(LivingEntity.class,
                context.mob().getBoundingBox().inflate(blocks), other -> other != context.mob() && other.isAlive()
                        && !other.isSpectator() && other.distanceTo(context.mob()) <= blocks && wanted.test(context.mob(), other)));
    }

    private static List<Target> only(@Nullable LivingEntity entity) {
        return entity == null ? List.of() : List.of(Target.of(entity));
    }

    private static List<Target> all(List<? extends LivingEntity> entities) {
        return entities.stream().map(Target::of).toList();
    }

    /** Places around the mob, evenly in a circle or just anywhere inside it. */
    private static Targeter spots(double blocks, int amount, boolean random) {
        return context -> {
            List<Target> spots = new ArrayList<>();
            RandomSource chance = context.mob().getRandom();
            for (int i = 0; i < amount; i++) {
                double angle = random ? chance.nextDouble() * Math.PI * 2 : Math.PI * 2 * i / amount;
                double distance = random ? blocks * Math.sqrt(chance.nextDouble()) : blocks;
                Vec3 spot = context.mob().position().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
                spots.add(Target.at(onGround(context.level(), spot)));
            }
            return spots;
        };
    }

    /** The floor at this spot, up to 3 blocks higher or lower. The spot itself if there's none. */
    private static Vec3 onGround(ServerLevel level, Vec3 spot) {
        for (int up : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            BlockPos floor = BlockPos.containing(spot.x, spot.y + up - 0.01, spot.z);
            VoxelShape shape = level.getBlockState(floor).getCollisionShape(level, floor);
            if (!shape.isEmpty() && level.getBlockState(floor.above()).getCollisionShape(level, floor.above()).isEmpty()) {
                return new Vec3(spot.x, floor.getY() + shape.max(Direction.Axis.Y), spot.z);
            }
        }
        return spot;
    }

    // ------------------------------------------------------------------ reading

    /** Reads {@code self}, {@code { players-within: 6 }} or {@code { enemies-within: 10, limit: 1, pick: random }}. */
    @Nullable
    static Targeter parse(ConfigNode node) {
        List<String> names = new ArrayList<>(Types.PLAIN.keySet());
        names.addAll(Types.WITH_RANGE.keySet());
        names.addAll(List.of("ring", "random-spots"));
        if (!node.isMap()) {
            String text = node.asText();
            if (text == null) return null;
            if (Types.PLAIN.containsKey(text)) return Types.PLAIN.get(text);
            node.error(names.contains(text) ? text + " needs a distance in blocks, like { " + text + ": 6 }"
                    : "'" + text + "' isn't a target." + Suggest.closest(text, names) + " Available: " + String.join(", ", names));
            return null;
        }
        List<String> found = node.keys().stream().filter(names::contains).toList();
        if (found.size() != 1) {
            node.error("a target needs exactly one of " + String.join(", ", names));
            return null;
        }
        String name = found.get(0);
        Targeter targeter;
        if (Types.PLAIN.containsKey(name)) {
            node.get(name);
            targeter = Types.PLAIN.get(name);
        } else {
            double blocks = node.requiredNumber(name, 0, 128);
            targeter = Types.WITH_RANGE.containsKey(name) ? Types.WITH_RANGE.get(name).apply(blocks)
                    : spots(blocks, node.integer("amount", 8, 1, 200), name.equals("random-spots"));
        }
        int limit = node.integer("limit", Integer.MAX_VALUE, 1, Integer.MAX_VALUE);
        String pick = node.text("pick", "nearest");
        List<String> picks = List.of("nearest", "farthest", "weakest", "random");
        if (!picks.contains(pick)) node.get("pick").error("pick must be one of " + String.join(", ", picks) + "." + Suggest.closest(pick, picks));
        node.finish();
        return limit == Integer.MAX_VALUE ? targeter : context -> pick(targeter.find(context), limit, pick, context.mob());
    }

    private static List<Target> pick(List<Target> from, int limit, String how, Mob mob) {
        List<Target> all = new ArrayList<>(from);
        Comparator<Target> byDistance = Comparator.comparingDouble(each -> each.position().distanceToSqr(mob.position()));
        switch (how) {
            case "farthest" -> all.sort(byDistance.reversed());
            case "weakest" -> all.sort(Comparator.comparingDouble(each -> each.entity() == null ? 0 : each.entity().getHealth()));
            case "random" -> Collections.shuffle(all, new Random(mob.getRandom().nextLong()));
            default -> all.sort(byDistance);
        }
        return List.copyOf(all.subList(0, Mth.clamp(limit, 0, all.size())));
    }
}
