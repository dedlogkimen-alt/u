package com.example.hammermod;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.network.NetworkHooks;

import java.util.UUID;

public class HammerEntity extends Entity {
    private static final int RISE_TICKS = 30;     // взлёт 1.5 секунды
    private static final int SHOOT_TICKS = 100;   // стрельба 5 секунд
    private static final int SHOOT_INTERVAL = 5;  // 4 стрелы в секунду

    private static final EntityDataAccessor<Boolean> ALONG_X =
            SynchedEntityData.defineId(HammerEntity.class, EntityDataSerializers.BOOLEAN);

    private static final java.util.List<EntityDataAccessor<BlockState>> PARTS =
            java.util.stream.IntStream.range(0, 5)
                    .mapToObj(i -> SynchedEntityData.defineId(HammerEntity.class, EntityDataSerializers.BLOCK_STATE))
                    .toList();

    private static final EntityDataAccessor<Boolean> RIDEABLE =
            SynchedEntityData.defineId(HammerEntity.class, EntityDataSerializers.BOOLEAN);

    // Плавное движение на клиенте
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ;

    private UUID target;
    private int age;

    public HammerEntity(EntityType<? extends HammerEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public void setup(UUID target, boolean alongX) {
        this.target = target;
        this.entityData.set(ALONG_X, alongX);
    }

    public boolean isAlongX() {
        return this.entityData.get(ALONG_X);
    }

    public void setParts(BlockState[] states) {
        for (int i = 0; i < PARTS.size(); i++) entityData.set(PARTS.get(i), states[i]);
    }

    public BlockState getPart(int i) {
        return entityData.get(PARTS.get(i));
    }

    public void setRideable() {
        entityData.set(RIDEABLE, true);
    }

    public boolean isRideable() {
        return entityData.get(RIDEABLE);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server)) {
            if (lerpSteps > 0) {
                setPos(getX() + (lerpX - getX()) / lerpSteps,
                        getY() + (lerpY - getY()) / lerpSteps,
                        getZ() + (lerpZ - getZ()) / lerpSteps);
                lerpSteps--;
            }
            return;
        }

        age++;
        noPhysics = !isVehicle(); // с седоком не пролетаем сквозь стены

        if (getFirstPassenger() instanceof Player rider) {
            drive(rider);
            return;
        }
        if (age <= RISE_TICKS) {
            setPos(getX(), getY() + 0.15, getZ());
            return;
        }

        Player player = target == null ? null : server.getPlayerByUUID(target);
        if (isRideable()) {
            // Ждёт рядом, чтобы на него можно было сесть
            if (player != null) follow(player, 3.0, 0.0, 0.6);
            return;
        }

        if (player == null || !player.isAlive() || age > RISE_TICKS + SHOOT_TICKS) {
            finish();
            return;
        }
        follow(player, 6.0, 3.0, 0.3);
        if (age % SHOOT_INTERVAL == 0) shoot(server, player);
    }

    private void follow(Player player, double distance, double height, double maxSpeed) {
        Vec3 away = new Vec3(getX() - player.getX(), 0, getZ() - player.getZ());
        away = away.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : away.normalize();
        Vec3 goal = player.position().add(away.scale(distance)).add(0, height, 0);
        Vec3 step = goal.subtract(position());

        if (step.length() > 40) {
            setPos(goal.x, goal.y, goal.z);
            return;
        }
        Vec3 move = step.scale(0.15);
        if (move.length() > maxSpeed) move = move.normalize().scale(maxSpeed);
        setPos(getX() + move.x, getY() + move.y, getZ() + move.z);
    }

    // W/S - вперёд и назад по направлению взгляда, A/D - вбок
    private void drive(Player rider) {
        Vec3 forward = rider.getLookAngle();
        Vec3 left = Vec3.directionFromRotation(0, rider.getYRot() - 90);
        Vec3 move = forward.scale(rider.zza).add(left.scale(rider.xxa)).scale(0.6);
        move(MoverType.SELF, move);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!isRideable()) return InteractionResult.PASS;
        if (!level().isClientSide) {
            if (!player.getUUID().equals(target)) return InteractionResult.PASS;
            if (player.isSecondaryUseActive()) {
                if (!isVehicle()) finish(); // Shift + ПКМ разбирает молоток
            } else {
                player.startRiding(this);
            }
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean isPickable() {
        return isRideable() && !isRemoved();
    }

    @Override
    public double getPassengersRidingOffset() {
        return 2.8;
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide && passenger instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 200));
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpSteps = 3;
    }

    private void shoot(ServerLevel server, Player player) {
        Arrow arrow = new Arrow(server, getX(), getY() + 0.5, getZ());
        double dx = player.getX() - arrow.getX();
        double dy = player.getY(0.33) - arrow.getY();
        double dz = player.getZ() - arrow.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);

        arrow.setOwner(this);
        arrow.setBaseDamage(1.0);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.shoot(dx, dy + flat * 0.2, dz, 1.6F, 3.0F);
        server.addFreshEntity(arrow);
        playSound(SoundEvents.ARROW_SHOOT, 1.0F, 1.0F);
    }

    private void finish() {
        for (int i = 0; i < PARTS.size(); i++) {
            spawnAtLocation(new ItemStack(getPart(i).getBlock()));
        }
        playSound(SoundEvents.ANVIL_BREAK, 1.0F, 1.0F);
        discard();
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(ALONG_X, true);
        this.entityData.define(RIDEABLE, false);
        for (var part : PARTS) this.entityData.define(part, Blocks.AIR.defaultBlockState());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Target")) target = tag.getUUID("Target");
        age = tag.getInt("Age");
        entityData.set(RIDEABLE, tag.getBoolean("Rideable"));
        for (int i = 0; i < PARTS.size(); i++) {
            entityData.set(PARTS.get(i), NbtUtils.readBlockState(
                    level().holderLookup(Registries.BLOCK), tag.getCompound("Part" + i)));
        }
        entityData.set(ALONG_X, tag.getBoolean("AlongX"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (target != null) tag.putUUID("Target", target);
        tag.putInt("Age", age);
        tag.putBoolean("Rideable", isRideable());
        for (int i = 0; i < PARTS.size(); i++) tag.put("Part" + i, NbtUtils.writeBlockState(getPart(i)));
        tag.putBoolean("AlongX", isAlongX());
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
