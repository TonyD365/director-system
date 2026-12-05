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

import java.util.function.BiConsumer;

/** Minecraft Live Director System: wireless cameras with tally lights, and a director desk that switches them. */
public class DirectorSystem implements ModInitializer {
    public static final String ID = "minecraft_live_director_system";
    public static final Logger LOGGER = LoggerFactory.getLogger(ID);

    private static BlockBehaviour.Properties dark(float strength) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(strength).noOcclusion();
    }

    private static BlockBehaviour.Properties cam() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F).noOcclusion().lightLevel(s -> s.getValue(CameraBlock.TALLY) == Tally.OFF ? 0 : 6);
    }

    public static final Block CAMERA = new CameraBlock(cam(), CameraKind.TRIPOD);
    public static final Block SLIDER_CAMERA = new CameraBlock(cam(), CameraKind.SLIDER);
    public static final Block JIB_CAMERA = new CameraBlock(cam(), CameraKind.JIB);
    public static final Block CRANE_CAMERA = new CameraBlock(cam(), CameraKind.CRANE);
    public static final Block DESK = new ConsoleBlock(dark(2.0F), Panel.DESK, DeskBlockEntity::new);
    public static final Block DESK_PART = new ConsolePartBlock(dark(2.0F).noLootTable(), Panel.DESK);
    public static final Block CCU = new ConsoleBlock(dark(2.0F), Panel.CCU, CcuBlockEntity::new);
    public static final Block CCU_PART = new ConsolePartBlock(dark(2.0F).noLootTable(), Panel.CCU);
    public static final Block SCREEN = new ScreenBlock(dark(1.5F).lightLevel(s -> 8), false);
    public static final Block MULTIVIEW = new ScreenBlock(dark(1.5F).lightLevel(s -> 8), true);
    public static final Item CAMERA_ITEM = new BlockItem(CAMERA, new FabricItemSettings());
    public static final Item SLIDER_ITEM = new BlockItem(SLIDER_CAMERA, new FabricItemSettings());
    public static final Item JIB_ITEM = new BlockItem(JIB_CAMERA, new FabricItemSettings());
    public static final Item CRANE_ITEM = new BlockItem(CRANE_CAMERA, new FabricItemSettings());
    public static final Item HANDHELD = new HandheldCameraItem(new FabricItemSettings().stacksTo(1));
    public static final Block SHOTGUN_MIC = new MicrophoneBlock(dark(1.0F), MicrophoneBlock.Kind.SHOTGUN);
    public static final Block BOOM_MIC = new MicrophoneBlock(dark(1.0F), MicrophoneBlock.Kind.BOOM);
    public static final Block LAVALIER_MIC = new MicrophoneBlock(dark(1.0F), MicrophoneBlock.Kind.LAVALIER);
    public static final Item SHOTGUN_ITEM = new BlockItem(SHOTGUN_MIC, new FabricItemSettings());
    public static final Item BOOM_ITEM = new BlockItem(BOOM_MIC, new FabricItemSettings());
    public static final Item LAVALIER_ITEM = new BlockItem(LAVALIER_MIC, new FabricItemSettings());
    public static final Item HEADPHONES = new HeadphonesItem(new FabricItemSettings().stacksTo(1));
    public static BlockEntityType<MicrophoneBlockEntity> MIC_BE;
    public static final Item DESK_ITEM = new BlockItem(DESK, new FabricItemSettings());
    public static final Item CCU_ITEM = new BlockItem(CCU, new FabricItemSettings());
    public static final Item SCREEN_ITEM = new BlockItem(SCREEN, new FabricItemSettings());
    public static final Item MULTIVIEW_ITEM = new BlockItem(MULTIVIEW, new FabricItemSettings());
    public static final Item REMOTE = new RemoteItem(new FabricItemSettings().stacksTo(1));
    public static BlockEntityType<CameraBlockEntity> CAMERA_BE;
    public static BlockEntityType<DeskBlockEntity> DESK_BE;
    public static BlockEntityType<CcuBlockEntity> CCU_BE;
    public static BlockEntityType<ScreenBlockEntity> SCREEN_BE;

    /** Set by the client: opens the text box for text field {@code index} of the desk at this position. */
    public static BiConsumer<BlockPos, Integer> openText = (pos, index) -> { };

    public static ResourceLocation id(String path) {
        return new ResourceLocation(ID, path);
    }

    private static void block(String name, Block block, Item item) {
        Registry.register(BuiltInRegistries.BLOCK, id(name), block);
        if (item != null) {
            Registry.register(BuiltInRegistries.ITEM, id(name), item);
        }
    }

    @Override
    public void onInitialize() {
        block("camera", CAMERA, CAMERA_ITEM);
        block("slider_camera", SLIDER_CAMERA, SLIDER_ITEM);
        block("jib_camera", JIB_CAMERA, JIB_ITEM);
        block("crane_camera", CRANE_CAMERA, CRANE_ITEM);
        block("director_desk", DESK, DESK_ITEM);
        block("director_desk_part", DESK_PART, null);
        block("camera_control_unit", CCU, CCU_ITEM);
        block("camera_control_unit_part", CCU_PART, null);
        block("audience_screen", SCREEN, SCREEN_ITEM);
        block("multiview_screen", MULTIVIEW, MULTIVIEW_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id("pairing_remote"), REMOTE);
        Registry.register(BuiltInRegistries.ITEM, id("handheld_camera"), HANDHELD);
        Registry.register(BuiltInRegistries.ITEM, id("director_headphones"), HEADPHONES);
        block("shotgun_microphone", SHOTGUN_MIC, SHOTGUN_ITEM);
        block("boom_microphone", BOOM_MIC, BOOM_ITEM);
        block("lavalier_microphone", LAVALIER_MIC, LAVALIER_ITEM);
        MIC_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("microphone"), FabricBlockEntityTypeBuilder.create(MicrophoneBlockEntity::new, SHOTGUN_MIC, BOOM_MIC, LAVALIER_MIC).build());
        CAMERA_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera"),
                FabricBlockEntityTypeBuilder.create(CameraBlockEntity::new, CAMERA, SLIDER_CAMERA, JIB_CAMERA, CRANE_CAMERA).build());
        DESK_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("director_desk"), FabricBlockEntityTypeBuilder.create(DeskBlockEntity::new, DESK).build());
        CCU_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera_control_unit"), FabricBlockEntityTypeBuilder.create(CcuBlockEntity::new, CCU).build());
        SCREEN_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("audience_screen"), FabricBlockEntityTypeBuilder.create(ScreenBlockEntity::new, SCREEN, MULTIVIEW).build());
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("main"), FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.minecraft_live_director_system"))
                .icon(() -> CAMERA_ITEM.getDefaultInstance())
                .displayItems((params, out) -> {
                    for (Item i : new Item[] {CAMERA_ITEM, SLIDER_ITEM, JIB_ITEM, CRANE_ITEM, HANDHELD, HEADPHONES, SHOTGUN_ITEM, BOOM_ITEM, LAVALIER_ITEM, DESK_ITEM, CCU_ITEM, SCREEN_ITEM, MULTIVIEW_ITEM, REMOTE}) {
                        out.accept(i);
                    }
                }).build());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(CameraTickets::tick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> CameraTickets.releaseAll());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((be, world) -> {
            if (be instanceof DeskBlockEntity d) {
                AudioRelay.DESKS.add(d);
                CameraTickets.sync(d);
            } else if (be instanceof MicrophoneBlockEntity m) {
                AudioRelay.MICS.add(m);
            } else if (be instanceof ScreenBlockEntity sc) {
                AudioRelay.SCREENS.add(sc);
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((be, world) -> {
            if (be instanceof DeskBlockEntity d) {
                CameraTickets.release(d);
            }
            AudioRelay.DESKS.remove(be);
            AudioRelay.MICS.remove(be);
            AudioRelay.SCREENS.remove(be);
        });
        DirectorConfig.get();   // writes config/directorsystem.json with its defaults on a first start, on a server too
        DeskNet.register();
        AudioNet.register();
        CraneNet.register();
        CamControl.register();
        RemoteChunks.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(PaMixer::tick);
        // VenueSound's speakers play through Simple Voice Chat: listen to them if it is installed (it is optional)
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("venuesound")) {
            VenueSoundBridge.connect();
        }
    }
}
