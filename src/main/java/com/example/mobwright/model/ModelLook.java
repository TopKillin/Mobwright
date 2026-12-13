package com.example.mobwright.model;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Suggest;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Everything about the Blockbench model of a mob or NPC. This is sent to players, who don't have its file.
 *
 * @param model      the name of the model, or empty if it looks like its base mob
 * @param animations which animations to play instead of the one with the same name. Several means one of them, none means nothing
 * @param attached   things on its body
 */
public record ModelLook(String model, Map<String, List<String>> animations, List<Attached> attached) {
    /**
     * Something that moves along with a bone.
     *
     * @param slot     what it wears or holds there, or empty
     * @param item     or this item
     * @param particle or an effect that keeps coming from there
     * @param rotate   in degrees
     * @param move     in pixels
     */
    public record Attached(String bone, String slot, ItemStack item, Optional<ParticleOptions> particle, double scale, Vec3 rotate, Vec3 move) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Vec3> VECTOR = StreamCodec.of((buffer, vector) -> buffer.writeVec3(vector), buffer -> buffer.readVec3());
        static final StreamCodec<RegistryFriendlyByteBuf, Attached> CODEC = StreamCodec.of((buffer, each) -> {
            buffer.writeUtf(each.bone);
            buffer.writeUtf(each.slot);
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, each.item);
            ByteBufCodecs.optional(ParticleTypes.STREAM_CODEC).encode(buffer, each.particle);
            buffer.writeDouble(each.scale);
            VECTOR.encode(buffer, each.rotate);
            VECTOR.encode(buffer, each.move);
        }, buffer -> new Attached(buffer.readUtf(), buffer.readUtf(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer),
                ByteBufCodecs.optional(ParticleTypes.STREAM_CODEC).decode(buffer), buffer.readDouble(), VECTOR.decode(buffer), VECTOR.decode(buffer)));

        /** What to draw there right now. */
        public ItemStack stack(LivingEntity mob) { return slot.isEmpty() ? item : mob.getItemBySlot(SLOTS.get(slot)); }
    }

    /** Found by themselves, if a model has bones with these names. */
    private static final Map<String, String> HANDS = Map.of("right_hand", "hand", "left_hand", "offhand");
    private static final Map<String, EquipmentSlot> SLOTS = Map.of("hand", EquipmentSlot.MAINHAND, "offhand", EquipmentSlot.OFFHAND,
            "head", EquipmentSlot.HEAD, "chest", EquipmentSlot.CHEST, "legs", EquipmentSlot.LEGS, "feet", EquipmentSlot.FEET);

    /** What a mob can be doing. */
    public static final List<String> MOMENTS = List.of("idle", "walk", "run", "swim", "fly", "sit", "talk", "attack", "work", "hurt", "spawn", "death");
    /** If a model has no animation for what's on the left, it shows the one on the right. */
    public static final Map<String, String> OTHERWISE = Map.of("run", "walk", "swim", "walk", "walk", "idle", "fly", "idle", "sit", "idle");

    public static final ModelLook NONE = of("");

    public static final StreamCodec<RegistryFriendlyByteBuf, ModelLook> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, ModelLook::model,
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list())), look -> new HashMap<>(look.animations()),
            Attached.CODEC.apply(ByteBufCodecs.list()), ModelLook::attached, ModelLook::new);

    /** Just the model, with everything else as usual. */
    public static ModelLook of(String model) { return new ModelLook(model, Map.of(), hands(List.of())); }

    public boolean isNone() { return model.isEmpty(); }

    private static Attached plain(String bone, String slot) { return new Attached(bone, slot, ItemStack.EMPTY, Optional.empty(), 1, Vec3.ZERO, Vec3.ZERO); }

    /** Adds the hands, unless someone already said what belongs there. */
    private static List<Attached> hands(List<Attached> others) {
        List<Attached> all = new ArrayList<>(others);
        HANDS.forEach((bone, slot) -> {
            if (others.stream().noneMatch(each -> each.bone().equals(bone))) all.add(plain(bone, slot));
        });
        return List.copyOf(all);
    }

    // ------------------------------------------------------------------ reading

    /** Reads {@code model}, {@code animations} and {@code attach}. Problems are noted. */
    public static ModelLook parse(ConfigNode node, GameLookup lookup) {
        String model = node.text("model", "");
        ConfigNode animations = node.get("animations");
        ConfigNode attach = node.get("attach");
        if (model.isEmpty()) {
            if (animations != null) animations.warn("this only works together with 'model:'");
            if (attach != null) attach.warn("this only works together with 'model:'");
            return NONE;
        }
        ModelInfo info = null;
        if (!model.matches("[a-z0-9_.-]+")) {
            node.get("model").error("model names can only use small letters, numbers, _ and -, like the file name without .geo.json");
        } else {
            info = lookup.models().check(node.get("model"), model);
        }
        return new ModelLook(model, readAnimations(animations, info), readAttached(attach, lookup, info));
    }

    private static Map<String, List<String>> readAnimations(@Nullable ConfigNode node, @Nullable ModelInfo info) {
        if (node == null) return Map.of();
        if (!node.isMap()) node.error("animations are written like { walk: stomp, attack: [slash, stab] }");
        Map<String, List<String>> result = new HashMap<>();
        for (String moment : node.keys()) {
            if (!MOMENTS.contains(moment)) {
                node.get(moment).error("there is no '" + moment + "' here." + Suggest.closest(moment, MOMENTS) + " Available: " + String.join(", ", MOMENTS));
                continue;
            }
            List<String> names = new ArrayList<>();
            for (ConfigNode item : node.items(moment)) {
                String name = item.asText();
                if (name == null || name.equals("none")) continue;
                names.add(name);
                String end = name.substring(name.lastIndexOf('.') + 1);
                if (info != null && !info.animations().contains(end)) item.warn("the model has no animation called '" + name + "'." + Suggest.closest(end, info.animations()));
            }
            result.put(moment, List.copyOf(names));
        }
        return Map.copyOf(result);
    }

    private static List<Attached> readAttached(@Nullable ConfigNode node, GameLookup lookup, @Nullable ModelInfo info) {
        if (node == null) return hands(List.of());
        if (!node.isMap()) node.error("this is written like { back: shield, right_hand: hand }, with the names of bones in front");
        List<Attached> result = new ArrayList<>();
        for (String bone : node.keys()) {
            if (info != null && !info.bones().containsKey(bone)) {
                node.get(bone).warn("the model has no bone called '" + bone + "'." + Suggest.closest(bone, info.bones().keySet()));
            }
            for (ConfigNode each : node.items(bone)) {
                Attached attached = readOne(bone, each.asOptions("item"), lookup);
                if (attached != null) result.add(attached);
            }
        }
        return hands(result);
    }

    @Nullable
    private static Attached readOne(String bone, ConfigNode options, GameLookup lookup) {
        ParticleOptions particle = options.has("particle") ? lookup.particle(options.get("particle")) : null;
        String what = options.has("particle") ? "" : options.requiredText("item");
        boolean slot = what != null && SLOTS.containsKey(what);
        ItemStack item = what == null || what.isEmpty() || slot || what.equals("none") ? ItemStack.EMPTY : lookup.item(options.get("item"));
        Attached attached = new Attached(bone, slot ? what : "", item == null ? ItemStack.EMPTY : item, Optional.ofNullable(particle),
                options.number("scale", 1, 0.05, 20), vector(options, "rotate"), vector(options, "move"));
        options.finish();
        return what == null ? null : attached;
    }

    /** Three numbers, like {@code [0, 90, 0]}. */
    private static Vec3 vector(ConfigNode options, String key) {
        if (!options.has(key)) return Vec3.ZERO;
        double[] numbers = new double[3];
        List<ConfigNode> items = options.items(key);
        try {
            for (int i = 0; i < 3; i++) numbers[i] = Double.parseDouble(items.get(i).asText());
            if (items.size() == 3) return new Vec3(numbers[0], numbers[1], numbers[2]);
        } catch (NumberFormatException | IndexOutOfBoundsException | NullPointerException e) {
            // explained below
        }
        options.get(key).error("'" + key + "' needs three numbers, like [0, 90, 0]");
        return Vec3.ZERO;
    }
}
