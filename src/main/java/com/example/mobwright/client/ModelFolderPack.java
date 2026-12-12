package com.example.mobwright.client;

import com.example.mobwright.MobwrightMod;
import com.example.mobwright.model.ModelFiles;
import com.example.mobwright.model.SkinFiles;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.flag.FeatureFlagSet;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Makes the game treat the models and skins folders as a resource pack that is always on,
 * so files can be dropped in without building one.
 */
final class ModelFolderPack extends AbstractPackResources {
    private final Map<String, Path> files;

    private ModelFolderPack(PackLocationInfo location, Map<String, Path> files) {
        super(location);
        this.files = files;
    }

    /** The folders are looked through again every time resources reload (F3+T). */
    static Pack create() {
        PackLocationInfo location = new PackLocationInfo("mobwright_models", Component.literal("Mobwright files"),
                PackSource.BUILT_IN, Optional.empty());
        Pack.ResourcesSupplier supplier = new Pack.ResourcesSupplier() {
            @Override
            public PackResources openPrimary(PackLocationInfo info) {
                Map<String, Path> files = new HashMap<>(ModelFiles.scan(MobwrightMod.folder().resolve("models")).resources());
                files.putAll(SkinFiles.scan(MobwrightMod.folder().resolve("skins")).resources());
                return new ModelFolderPack(info, files);
            }

            @Override
            public PackResources openFull(PackLocationInfo info, Pack.Metadata metadata) {
                return openPrimary(info);
            }
        };
        Pack.Metadata metadata = new Pack.Metadata(Component.literal("Models and skins from config/mobwright"),
                PackCompatibility.COMPATIBLE, FeatureFlagSet.of(), List.of(), false);
        return new Pack(location, supplier, metadata, new PackSelectionConfig(true, Pack.Position.TOP, false));
    }

    @Nullable
    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        return null;
    }

    @Nullable
    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation location) {
        if (type != PackType.CLIENT_RESOURCES || !location.getNamespace().equals(MobwrightMod.MODID)) return null;
        Path file = files.get(location.getPath());
        return file == null ? null : IoSupplier.create(file);
    }

    @Override
    public void listResources(PackType type, String namespace, String folder, ResourceOutput output) {
        if (type != PackType.CLIENT_RESOURCES || !namespace.equals(MobwrightMod.MODID)) return;
        files.forEach((path, file) -> {
            if (path.startsWith(folder + "/")) {
                output.accept(ResourceLocation.fromNamespaceAndPath(namespace, path), IoSupplier.create(file));
            }
        });
    }

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of(MobwrightMod.MODID) : Set.of();
    }

    @Override
    public void close() {}
}
