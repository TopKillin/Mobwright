package com.example.mobwright.link;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.config.Problems;
import com.example.mobwright.mob.MobLoader;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.skill.Skill;
import com.example.mobwright.skill.SkillRunner;
import com.example.mobwright.work.Buildings;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.yaml.snakeyaml.nodes.Node;

import javax.annotation.Nullable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * Custom items from the Itemwright mod, if it's installed. Mobs can use its items, and its items can use our skills
 * ({@code do:}).
 *
 * Like {@link MagicSpellsLink}, this finds the other mod's code by name while the game runs, so Mobwright can be built and
 * played without it. Itemwright keeps {@code ItemwrightApi} the same for this.
 */
public final class ItemwrightLink {
    public static final String MOD = "itemwright";
    private static final String API = "com.example.itemwright.api.ItemwrightApi";

    /** Null if Itemwright isn't installed or isn't a version we understand. */
    @Nullable private static final ItemwrightLink INSTANCE = connect();

    private final Method ids, create, idOf, reload, problems;

    private ItemwrightLink() throws ReflectiveOperationException {
        Class<?> api = Class.forName(API);
        ids = api.getMethod("ids");
        create = api.getMethod("create", String.class);
        idOf = api.getMethod("idOf", ItemStack.class);
        reload = api.getMethod("reload", MinecraftServer.class);
        problems = api.getMethod("problems");

        Class<?> reader = Class.forName(API + "$SkillReader");
        InvocationHandler handler = (proxy, method, arguments) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "equals" -> proxy == arguments[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> "Mobwright's skills";
                };
            }
            @SuppressWarnings("unchecked") BiConsumer<String, Boolean> problem = (BiConsumer<String, Boolean>) arguments[5];
            return read((String) arguments[0], (int) arguments[1], (String) arguments[2], (String) arguments[3], (Node) arguments[4], problem);
        };
        Predicate<LivingEntity> acting = SkillRunner::isActing;
        api.getMethod("addSkills", String.class, reader, Predicate.class)
                .invoke(null, "do", Proxy.newProxyInstance(reader.getClassLoader(), new Class<?>[]{reader}, handler), acting);
        // Mobs hold copies of the items, so they have to be made again.
        Runnable again = () -> Mobs.reload(ServerLifecycleHooks.getCurrentServer());
        api.getMethod("onReload", Runnable.class).invoke(null, again);
    }

    @Nullable
    private static ItemwrightLink connect() {
        if (!ModList.get().isLoaded(MOD)) return null;
        try {
            ItemwrightLink link = new ItemwrightLink();
            MobwrightMod.LOGGER.info("Found Itemwright: mobs can use its items");
            return link;
        } catch (ReflectiveOperationException | LinkageError e) {
            MobwrightMod.LOGGER.error("Itemwright is installed, but this version doesn't work with Mobwright", e);
            return null;
        }
    }

    /** Makes the connection while the game loads, before Itemwright reads its files. */
    public static void start() { isAvailable(); }

    public static boolean isAvailable() { return INSTANCE != null; }

    /** The id of a custom item. Null for a normal item. */
    @Nullable
    public static String idOf(ItemStack stack) { return INSTANCE == null || stack.isEmpty() ? null : (String) call(INSTANCE.idOf, stack); }

    /** One of every custom item, by id. */
    public static Map<String, ItemStack> items() {
        Map<String, ItemStack> items = new HashMap<>();
        if (INSTANCE == null) return items;
        for (Object id : (Set<?>) call(INSTANCE.ids)) items.put((String) id, (ItemStack) call(INSTANCE.create, id));
        return items;
    }

    /** Reads the items again, and then also everything of ours. */
    public static void reload(MinecraftServer server) {
        if (INSTANCE == null) Mobs.reload(server);
        else call(INSTANCE.reload, server);
    }

    /** What's wrong with the item files. */
    @SuppressWarnings("unchecked")
    public static List<String> problems() { return INSTANCE == null ? List.of() : (List<String>) call(INSTANCE.problems); }

    /** Reads one skill of an item. See {@code ItemwrightApi.SkillReader}. */
    @Nullable
    private static BiFunction<LivingEntity, LivingEntity, Long> read(String item, int number, String file, String where, Node written,
                                                                     BiConsumer<String, Boolean> problem) {
        Problems problems = new Problems();
        ConfigNode node = ConfigNode.of(written, problems, file, where);
        GameLookup lookup = new GameLookup(ServerLifecycleHooks.getCurrentServer().registryAccess(), items(), Buildings.names(Mobs.folder()), Mobs.models());
        Skill skill = node == null ? null : Skill.parseForItem(item, number, node, lookup);
        MobLoader.checkReferences(lookup, Mobs.lastLoad());
        problems.all().forEach(each -> problem.accept(each.toString(), each.blocking()));
        if (skill == null || problems.errorCount() > 0) return null;
        return (user, other) -> {
            long wait = SkillRunner.cooldownLeft(user, skill);
            if (wait <= 0) SkillRunner.start(user, skill, other);
            return wait;
        };
    }

    private static Object call(Method method, Object... arguments) {
        try {
            return method.invoke(null, arguments);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Itemwright had a problem in " + method.getName(), e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
