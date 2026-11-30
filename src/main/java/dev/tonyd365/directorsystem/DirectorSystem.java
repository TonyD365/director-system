package dev.tonyd365.directorsystem;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.item.v1.FabricItemSettings;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Consumer;

/** Minecraft Live Director System: wireless cameras with tally lights, and a director desk that switches them. */
public class DirectorSystem implements ModInitializer {
    public static final String ID = "directorsystem";
    public static final Logger LOGGER = LoggerFactory.getLogger(ID);

    public static final Block CAMERA = new CameraBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
            .strength(1.5F).noOcclusion().lightLevel(s -> s.getValue(CameraBlock.TALLY) == Tally.OFF ? 0 : 6));
    public static final Block DESK = new DeskBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
            .strength(2.0F).noOcclusion());
    public static final Item CAMERA_ITEM = new BlockItem(CAMERA, new FabricItemSettings());
    public static final Item DESK_ITEM = new BlockItem(DESK, new FabricItemSettings());
    public static final Item REMOTE = new RemoteItem(new FabricItemSettings().stacksTo(1));
    public static BlockEntityType<CameraBlockEntity> CAMERA_BE;
    public static BlockEntityType<DeskBlockEntity> DESK_BE;

    /** Set by the client: opens the desk screen for the desk at this position. */
    public static Consumer<BlockPos> openDeskScreen = pos -> { };

    public static ResourceLocation id(String path) {
        return new ResourceLocation(ID, path);
    }

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.BLOCK, id("camera"), CAMERA);
        Registry.register(BuiltInRegistries.BLOCK, id("director_desk"), DESK);
        Registry.register(BuiltInRegistries.ITEM, id("camera"), CAMERA_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id("director_desk"), DESK_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id("pairing_remote"), REMOTE);
        CAMERA_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera"),
                FabricBlockEntityTypeBuilder.create(CameraBlockEntity::new, CAMERA).build());
        DESK_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("director_desk"),
                FabricBlockEntityTypeBuilder.create(DeskBlockEntity::new, DESK).build());
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("main"), FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.directorsystem"))
                .icon(() -> CAMERA_ITEM.getDefaultInstance())
                .displayItems((params, out) -> {
                    out.accept(CAMERA_ITEM);
                    out.accept(DESK_ITEM);
                    out.accept(REMOTE);
                }).build());
        DeskNet.register();
    }
}
