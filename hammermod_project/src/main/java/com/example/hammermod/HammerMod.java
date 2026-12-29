package com.example.hammermod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(HammerMod.MODID)
public class HammerMod {
    public static final String MODID = "hammermod";

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MODID);

    public static final RegistryObject<EntityType<HammerEntity>> HAMMER = ENTITIES.register("hammer",
            () -> EntityType.Builder.<HammerEntity>of(HammerEntity::new, MobCategory.MISC)
                    .sized(1.0F, 3.0F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("hammer"));

    public static final TagKey<Block> HEAD = BlockTags.create(new ResourceLocation(MODID, "head"));
    public static final TagKey<Block> HANDLE = BlockTags.create(new ResourceLocation(MODID, "handle"));

    public static final TagKey<Block> FLYING_HANDLE =
            BlockTags.create(new ResourceLocation(MODID, "flying_handle"));

    public HammerMod() {
        ENTITIES.register(FMLJavaModLoadingContext.get().getModEventBus());
        MinecraftForge.EVENT_BUS.addListener(this::onPlace);
    }

    private void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;

        BlockPos placed = event.getPos().immutable();
        MinecraftServer server = level.getServer();
        // Проверяем чуть позже, когда Forge закончит установку блока
        server.tell(new TickTask(server.getTickCount(), () -> tryActivate(level, placed, player)));
    }

    private void tryActivate(ServerLevel level, BlockPos placed, ServerPlayer player) {
        for (Direction dir : new Direction[]{Direction.EAST, Direction.SOUTH}) {
            // Поставленный блок может быть любой частью молотка
            BlockPos[] bases = {
                    placed, placed.relative(dir), placed.relative(dir.getOpposite()),
                    placed.below(), placed.below(2)
            };
            for (BlockPos base : bases) {
                if (matches(level, base, dir)) {
                    activate(level, base, dir, player);
                    return;
                }
            }
        }
    }

    private boolean matches(ServerLevel level, BlockPos base, Direction dir) {
        for (int i = -1; i <= 1; i++) {
            if (!level.getBlockState(base.relative(dir, i)).is(HEAD)) return false;
        }
        return level.getBlockState(base.above(1)).is(HANDLE)
                && level.getBlockState(base.above(2)).is(HANDLE);
    }

    private void activate(ServerLevel level, BlockPos base, Direction dir, ServerPlayer player) {
        // Запоминаем блоки до того, как убрать их: 3 блока головы, затем 2 блока ручки
        BlockState[] parts = {
                level.getBlockState(base.relative(dir, -1)),
                level.getBlockState(base),
                level.getBlockState(base.relative(dir, 1)),
                level.getBlockState(base.above(1)),
                level.getBlockState(base.above(2))
        };
        for (int i = -1; i <= 1; i++) level.removeBlock(base.relative(dir, i), false);
        level.removeBlock(base.above(1), false);
        level.removeBlock(base.above(2), false);

        HammerEntity hammer = new HammerEntity(HAMMER.get(), level);
        hammer.setPos(base.getX() + 0.5, base.getY(), base.getZ() + 0.5);
        hammer.setup(player.getUUID(), dir == Direction.EAST);
        hammer.setParts(parts);
        boolean rideable = parts[3].is(FLYING_HANDLE) && parts[4].is(FLYING_HANDLE);
        for (int i = 0; i < 3; i++) rideable &= parts[i].is(net.minecraft.world.level.block.Blocks.OBSIDIAN);
        if (rideable) hammer.setRideable();
        level.addFreshEntity(hammer);
        level.playSound(null, base, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 0.6F);
    }
}
