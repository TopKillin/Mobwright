package com.example.mobwright.editor;

import com.example.mobwright.config.ConfigNode;
import com.example.mobwright.config.GameLookup;
import com.example.mobwright.mob.MobDefinition;
import com.example.mobwright.mob.Mobs;
import com.example.mobwright.model.SkinFiles;
import com.example.mobwright.npc.NpcDefinition;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.Set;

/** What can be made and changed in the game. */
public enum EntryKind implements StringRepresentable {
    MOB("mob", "mobs") {
        @Override
        public Set<String> ids() { return Mobs.definitions().keySet(); }

        @Override
        @Nullable
        public String fileOf(String id) {
            MobDefinition mob = Mobs.definitions().get(id);
            return mob == null ? null : mob.file();
        }

        @Override
        void check(String id, ConfigNode node, GameLookup lookup, Path folder) { MobDefinition.parse(id, node, lookup); }
    },
    NPC("NPC", "npcs") {
        @Override
        public Set<String> ids() { return Mobs.npcs().keySet(); }

        @Override
        @Nullable
        public String fileOf(String id) {
            NpcDefinition npc = Mobs.npcs().get(id);
            return npc == null ? null : npc.file();
        }

        @Override
        void check(String id, ConfigNode node, GameLookup lookup, Path folder) {
            NpcDefinition.parse(id, node, lookup, SkinFiles.scan(folder.resolve("skins")));
        }
    };

    public static final Codec<EntryKind> CODEC = StringRepresentable.fromEnum(EntryKind::values);
    public static final StreamCodec<ByteBuf, EntryKind> STREAM_CODEC = ByteBufCodecs.BOOL.map(npc -> npc ? NPC : MOB, kind -> kind == NPC);

    private final String label;
    private final String folder;

    EntryKind(String label, String folder) {
        this.label = label;
        this.folder = folder;
    }

    /** For messages, like "there is no mob called ...". */
    public String label() { return label; }

    /** The folder in config/mobwright. */
    public String folder() { return folder; }

    @Override
    public String getSerializedName() { return folder; }

    public abstract Set<String> ids();

    /** The file it's in, seen from config/mobwright. Null if it doesn't exist. */
    @Nullable
    public abstract String fileOf(String id);

    /** Notes everything that's wrong with it. */
    abstract void check(String id, ConfigNode node, GameLookup lookup, Path folder);
}
