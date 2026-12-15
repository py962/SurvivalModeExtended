package com.terrainlab.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Two-seat boat with a moving overhead light, a temporary bed for sleeping aboard,
 * and special handling while it is carried on a lead by a Happy Ghast.
 */
public class HouseboatEntity extends Boat {

    private static final double SLEEP_SPEED_THRESHOLD = 0.01;

    private BlockPos tempBedPos = null;
    private BlockPos tempBedFootPos = null;
    private boolean isSleepingInBoat = false;

    // Owner's pet walking over to board (see callPet), and pets that boarded with their owner aboard.
    private static final double PET_CALL_RADIUS = 16.0;
    private static final int PET_CALL_TICKS = 200;
    private UUID pendingPetUUID = null;
    private long pendingPetUntil = 0L;
    private final java.util.Set<UUID> escortedPets = new java.util.HashSet<>();
    private BlockPos lastLightPos = null;
    private UUID sleepingPlayerUUID = null;

    // Last tick's rider, used to re-seat a player who is dismounted mid-air while
    // suspended if HouseboatDismountHandler's mount-event cancel is bypassed.
    private UUID lastRiderUUID = null;

    public HouseboatEntity(EntityType<? extends Boat> type, Level level, Supplier<Item> dropItem) {
        super(type, level, dropItem);
    }

    /**
     * Returns true if a solid collision shape is beneath or touching the boat.
     * Water, air, lily pads and non-solid blocks do not count.
     */
    private boolean hasSolidSupportOrContact() {
        AABB box = this.getBoundingBox();

        double epsilon = 0.001;

        int minX = BlockPos.containing(box.minX + epsilon, box.minY - epsilon, box.minZ + epsilon).getX();
        int maxX = BlockPos.containing(box.maxX - epsilon, box.minY - epsilon, box.maxZ - epsilon).getX();
        int minY = BlockPos.containing(box.minX, box.minY - epsilon, box.minZ).getY();
        int maxY = BlockPos.containing(box.minX, box.maxY, box.minZ).getY();
        int minZ = BlockPos.containing(box.minX + epsilon, box.minY - epsilon, box.minZ + epsilon).getZ();
        int maxZ = BlockPos.containing(box.maxX - epsilon, box.minY - epsilon, box.maxZ - epsilon).getZ();

        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            BlockState state = level().getBlockState(pos);

            if (state.is(Blocks.LILY_PAD)) {
                continue;
            }

            if (!state.getCollisionShape(level(), pos).isEmpty()) {
                return true;
            }
        }

        return false;
    }


    @Override
    protected double rideHeight(EntityDimensions dimensions) {
        return 0.2;
    }

    @Override
    protected int getMaxPassengers() {
        return 2;
    }

    @Override
    protected float getSinglePassengerXOffset() {
        return 0.3F;
    }

    // Full override: AbstractBoat ignores getSinglePassengerXOffset() with two passengers.
    // Pilot (index 0) sits centred and forward; the passenger sits just behind the mast, out of the pilot's way.
    @Override
    protected Vec3 getPassengerAttachmentPoint(net.minecraft.world.entity.Entity entity,
                                               EntityDimensions dimensions, float scale) {
        float forwardOffset = this.getSinglePassengerXOffset();
        float sideOffset = 0.0F;
        if (this.getPassengers().size() > 1) {
            int i = this.getPassengers().indexOf(entity);
            if (i == 0) {
                forwardOffset = 0.3F;
                sideOffset = 0.0F;
                if (entity instanceof net.minecraft.world.entity.animal.Animal) {
                    forwardOffset += 0.2F;
                }
            } else {
                // In line with the mast, which is half a block off centre.
                forwardOffset = -0.4F;
                sideOffset = -0.5F;
            }
        }
        return new Vec3(sideOffset, this.rideHeight(dimensions), forwardOffset).yRot(-this.getYRot() * (float) (Math.PI / 180.0));
    }

    // Damage is scaled to 10% so stray hits don't break the boat. Creative attacks skip
    // vanilla's instant-destroy branch and use the same scaled accumulation curve.
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (VehicleSleepGuard.blocks(this, source)) {
            return false;
        }
        boolean isCreativeAttack = source.getEntity() instanceof Player player
                && player.getAbilities().instabuild;

        if (isCreativeAttack) {
            this.setDamage(this.getDamage() + amount * 1.0F);
            this.markHurt();

            if (this.getDamage() > 40.0F) {
                this.destroy(level, source);
            }
            return true;
        }

        return super.hurtServer(level, source, amount * 0.1F);
    }

    // Pick radius inflates the area the crosshair can target. A seated rider's eyes are about
    // 1.22 above the boat's base; with 1.2 the area reaches 1.76, so the rider's eyes are inside it
    // and the game targets this boat wherever they look (right-clicks with bows, food and shields
    // and every left-click went to the boat). 0.5 keeps the area (top 1.06) below the rider's eyes,
    // and vanilla never targets a rider's own vehicle from outside. The old 1.2 is kept only while
    // a rider has both hands empty, so the empty-hand click to sleep still reaches the boat.
    @Override
    public float getPickRadius() {
        for (Entity passenger : this.getPassengers()) {
            if (passenger instanceof Player rider
                    && rider.getMainHandItem().isEmpty()
                    && rider.getOffhandItem().isEmpty()) {
                return 1.2F;
            }
        }
        return 0.5F;
    }

    // getControllingPassenger() is deliberately not overridden: AbstractBoat.tick() treats
    // a null controller as "nobody driving" and would auto-seat nearby mobs.

    // While suspended, the server owns the boat's position so HappyGhastMixin's snapTo()
    // calls take effect instead of being overridden by the rider's client.
    @Override
    public boolean isClientAuthoritative() {
        if (isSuspendedFromGhast()) return false;
        return super.isClientAuthoritative();
    }

    // Client half of the above: makes the rider's client apply server position updates.
    // This also stops vanilla's paddle packet; HouseboatClientPaddleSyncMixin resends it.
    @Override
    protected boolean isLocalClientAuthoritative() {
        if (isSuspendedFromGhast()) return false;
        return super.isLocalClientAuthoritative();
    }

    // No lead spring physics while suspended; the lead is visual only.
    @Override
    public void closeRangeLeashBehaviour(Entity entity) {
        if (isSuspendedFromGhast()) return;
        super.closeRangeLeashBehaviour(entity);
    }

    @Override
    public boolean checkElasticInteractions(Entity entity,
                                            Leashable.LeashData leashData) {
        if (isSuspendedFromGhast()) {
            leashData.angularMomentum = 0;
            return false;
        }
        return super.checkElasticInteractions(entity, leashData);
    }

    public boolean isSuspendedFromGhast() {
        Leashable.LeashData leashData = getLeashData();
        if (leashData == null) return false;
        if (leashData.leashHolder == null) return false;
        return leashData.leashHolder instanceof HappyGhast;
    }

    // Set by HappyGhastMixin when descent stops. Not derived from onGround(), which
    // Entity#move recomputes every tick and can flicker false, blocking dismount.
    private boolean terrainlab$restingOnSurface = false;

    public void terrainlab$setRestingOnSurface(boolean resting) {
        this.terrainlab$restingOnSurface = resting;
    }

    public boolean isInAir() {
        if (terrainlab$restingOnSurface) return false;
        return !this.onGround() &&
                !this.isInWater() &&
                !this.isInLava();
    }

    @Override
    public void leashTooFarBehaviour() {
        if (isSuspendedFromGhast()) return;
        super.leashTooFarBehaviour();
    }

    @Override
    public double leashSnapDistance() {
        if (isSuspendedFromGhast()) return Double.MAX_VALUE;
        return super.leashSnapDistance();
    }

    // Hostile mobs never take a seat; pets, villagers and other mobs still can.
    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return !(passenger instanceof net.minecraft.world.entity.monster.Enemy) && super.canAddPassenger(passenger);
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (level().isClientSide()) return;
        if (passenger instanceof Player player && getFirstPassenger() == player) {
            callPet(player);
        } else if (passenger instanceof net.minecraft.world.entity.TamableAnimal pet
                && getFirstPassenger() instanceof Player owner && pet.isOwnedBy(owner)) {
            escortedPets.add(pet.getUUID());
        }
    }

    /** The nearest pet following the new helmsman (not sitting, not bed-anchored) walks over to board. */
    private void callPet(Player owner) {
        if (getPassengers().size() >= getMaxPassengers()) return;
        net.minecraft.world.entity.TamableAnimal nearest = null;
        double best = PET_CALL_RADIUS * PET_CALL_RADIUS;
        for (net.minecraft.world.entity.TamableAnimal pet : level().getEntitiesOfClass(
                net.minecraft.world.entity.TamableAnimal.class, getBoundingBox().inflate(PET_CALL_RADIUS))) {
            if (!pet.isAlive() || !pet.isTame() || !pet.isOwnedBy(owner) || pet.isOrderedToSit()
                    || pet.isPassenger()
                    || pet.getData(com.terrainlab.registry.ModAttachments.ANCHOR_BED_POS.get()).isPresent()) {
                continue;
            }
            double distance = pet.distanceToSqr(this);
            if (distance < best) {
                best = distance;
                nearest = pet;
            }
        }
        if (nearest != null) {
            pendingPetUUID = nearest.getUUID();
            pendingPetUntil = level().getGameTime() + PET_CALL_TICKS;
        }
    }

    private void tickPendingPet() {
        if (pendingPetUUID == null || !(level() instanceof ServerLevel serverLevel)) return;
        if (!(serverLevel.getEntity(pendingPetUUID) instanceof net.minecraft.world.entity.TamableAnimal pet)
                || !(getFirstPassenger() instanceof Player owner) || !pet.isOwnedBy(owner)
                || pet.isPassenger() || getPassengers().size() >= getMaxPassengers()
                || level().getGameTime() > pendingPetUntil) {
            pendingPetUUID = null;
            return;
        }
        if (pet.distanceTo(this) < getBbWidth() / 2.0F + 1.5F) {
            if (pet.startRiding(this)) {
                escortedPets.add(pet.getUUID());
            }
            pendingPetUUID = null;
        } else if (tickCount % 10 == 0) {
            pet.getNavigation().moveTo(this, 1.2);
        }
    }

    /** A pet that boarded with its owner stays aboard until the owner leaves (sleeping aboard doesn't count). */
    private void tickEscortedPets() {
        if (escortedPets.isEmpty() || isSleepingInBoat) return;
        for (Entity passenger : java.util.List.copyOf(getPassengers())) {
            if (passenger instanceof net.minecraft.world.entity.TamableAnimal pet
                    && escortedPets.contains(pet.getUUID())) {
                net.minecraft.world.entity.LivingEntity owner = pet.getOwner();
                if (owner != null && owner.getVehicle() != this && !owner.isSleeping()) {
                    pet.stopRiding();
                    escortedPets.remove(pet.getUUID());
                }
            }
        }
        escortedPets.removeIf(id -> getPassengers().stream().noneMatch(p -> p.getUUID().equals(id)));
    }

    /**
     * Lifts the boat onto ice it runs into from the water, so it can carry on across a frozen
     * surface. Climbs towards the lead holder when towed, otherwise the way the boat faces. Runs on
     * the controlling client too, as boat movement is client-driven.
     */
    private void climbOntoIce() {
        if (!this.horizontalCollision) return;
        AABB box = this.getBoundingBox();
        BlockPos bottom = BlockPos.containing(this.getX(), box.minY + 0.05, this.getZ());
        if (!level().getFluidState(bottom).is(net.minecraft.tags.FluidTags.WATER)) return;

        float yawRad = this.getYRot() * (float) (Math.PI / 180.0);
        Vec3 direction = new Vec3(-net.minecraft.util.Mth.sin(yawRad), 0, net.minecraft.util.Mth.cos(yawRad));
        Entity holder = this.getControllingPassenger() == null ? this.getLeashHolder() : null;
        if (holder != null) {
            Vec3 towards = new Vec3(holder.getX() - this.getX(), 0, holder.getZ() - this.getZ());
            if (towards.lengthSqr() > 1.0E-4) direction = towards.normalize();
        }
        Vec3 forward = direction.scale(0.3);
        AABB ahead = box.move(forward);

        double top = Double.NEGATIVE_INFINITY;
        for (BlockPos pos : BlockPos.betweenClosed(
                net.minecraft.util.Mth.floor(ahead.minX), net.minecraft.util.Mth.floor(ahead.minY), net.minecraft.util.Mth.floor(ahead.minZ),
                net.minecraft.util.Mth.floor(ahead.maxX), net.minecraft.util.Mth.floor(ahead.maxY), net.minecraft.util.Mth.floor(ahead.maxZ))) {
            BlockState state = level().getBlockState(pos);
            for (AABB part : state.getCollisionShape(level(), pos).toAabbs()) {
                AABB placed = part.move(pos);
                if (!placed.intersects(ahead)) continue;
                if (!state.is(net.minecraft.tags.BlockTags.ICE)) return; // only ice, never ordinary shore
                top = Math.max(top, placed.maxY);
            }
        }

        double lift = top - box.minY + 0.001;
        if (lift <= 0 || lift > 0.75) return;
        if (!level().noCollision(this, ahead.move(0, lift, 0))) return;
        for (Entity rider : this.getPassengers()) {
            if (!level().noCollision(rider, rider.getBoundingBox().move(forward).move(0, lift, 0))) return;
        }
        // Step forward as well as up, so the boat rests on the ice instead of dropping back.
        this.setPos(this.getX() + forward.x, this.getY() + lift, this.getZ() + forward.z);
    }

    @Override
    public void tick() {
        super.tick();
        climbOntoIce();

        if (level().isClientSide()) return;

        VehicleSleepGuard.tickVehicle(this);
        VehicleSleepGuard.clearDeck(this);
        tickPendingPet();
        tickEscortedPets();

        // Re-seat a rider who left the boat mid-air while suspended (see lastRiderUUID).
        Player currentRider = getFirstPassenger() instanceof Player p ? p : null;
        if (lastRiderUUID != null && currentRider == null
                && isSuspendedFromGhast() && isInAir()
                && level() instanceof ServerLevel serverLevel) {
            Entity maybeRider = serverLevel.getEntity(lastRiderUUID);
            // Riding something else means they climbed onto the ghast: the intended mid-air exit.
            if (maybeRider instanceof ServerPlayer sp && sp.isAlive() && !sp.isRemoved()
                    && !sp.isPassenger()) {
                sp.startRiding(this, true, false);
                currentRider = sp;
            }
        }
        lastRiderUUID = currentRider != null ? currentRider.getUUID() : null;

        updateLight();

        if (isSleepingInBoat) {
            this.setDeltaMovement(Vec3.ZERO);
        }

        if (tempBedPos != null && isSleepingInBoat) {
            boolean anySleeping = false;
            for (Player p : level().getEntitiesOfClass(Player.class,
                    new AABB(tempBedPos).inflate(3))) {
                if (p.isSleeping()) {
                    anySleeping = true;
                    break;
                }
            }

            if (!anySleeping) {
                removeTempBed();
                isSleepingInBoat = false;
                VehicleSleepGuard.startGrace(this);
                if (sleepingPlayerUUID != null && level() instanceof ServerLevel graceLevel
                        && graceLevel.getEntity(sleepingPlayerUUID) instanceof Player sleeper) {
                    VehicleSleepGuard.startGrace(sleeper);
                }

                if (sleepingPlayerUUID != null && level() instanceof ServerLevel serverLevel) {
                    Entity sleeper = serverLevel.getEntity(sleepingPlayerUUID);
                    if (sleeper instanceof ServerPlayer sp) {
                        sp.snapTo(this.getX(),
                                this.getY() + rideHeight(getDimensions(getPose())),
                                this.getZ(), sp.getYRot(), sp.getXRot());
                        sp.startRiding(this, true, false);
                    }
                    sleepingPlayerUUID = null;
                }
            }
        }

        if (tempBedPos != null && !isSleepingInBoat) {
            removeTempBed();
        }
    }

    private void updateLight() {
        BlockPos currentPos = this.blockPosition().above(3);

        if (!isFreeForLight(currentPos)) {
            currentPos = this.blockPosition().above(2);
            if (!isFreeForLight(currentPos)) {
                currentPos = null;
            }
        }

        if (currentPos != null && currentPos.equals(lastLightPos)) return;

        if (lastLightPos != null) {
            BlockState existing = level().getBlockState(lastLightPos);
            if (existing.is(Blocks.LIGHT)) {
                level().setBlock(lastLightPos, Blocks.AIR.defaultBlockState(), 3);
            }
        }

        if (currentPos == null) {
            lastLightPos = null;
            return;
        }

        BlockState lightState = Blocks.LIGHT.defaultBlockState()
                .setValue(LightBlock.LEVEL, 15)
                .setValue(BlockStateProperties.WATERLOGGED, false);
        level().setBlock(currentPos, lightState, 3);
        lastLightPos = currentPos;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide() && lastLightPos != null) {
            if (level().getBlockState(lastLightPos).is(Blocks.LIGHT)) {
                level().setBlock(lastLightPos, Blocks.AIR.defaultBlockState(), 3);
            }
            lastLightPos = null;
        }
        removeTempBed();
        super.remove(reason);
    }

    // Empty-hand click while already aboard sleeps; shift is reserved for descent/dismount.
    // Empty-hand click from outside mounts; any other click goes to vanilla.
    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
        boolean alreadyRiding = this.getPassengers().contains(player);
        boolean emptyHand = player.getItemInHand(hand).isEmpty();

        if (alreadyRiding && emptyHand) {
            if (!level().isClientSide() && player instanceof ServerPlayer serverPlayer) {
                if (isSleepingInBoat) {
                    serverPlayer.sendOverlayMessage(Component.literal("Someone is already sleeping."));
                } else {
                    if (isSuspendedFromGhast() || isStationary()) {
                        trySleepPlayer(serverPlayer);
                    } else {
                        serverPlayer.sendOverlayMessage(Component.literal("The boat must be still to sleep."));
                    }
                }
            }
            return InteractionResult.CONSUME;
        }

        if (!emptyHand) {
            return super.interact(player, hand, location);
        }

        if (!level().isClientSide() && !player.startRiding(this)) {
            return InteractionResult.PASS;
        }
        return InteractionResult.SUCCESS;
    }

    private boolean isStationary() {
        Vec3 movement = this.getDeltaMovement();
        return Math.abs(movement.x) < SLEEP_SPEED_THRESHOLD
                && Math.abs(movement.z) < SLEEP_SPEED_THRESHOLD;
    }

    private void trySleepPlayer(ServerPlayer player) {
        Level level = player.level();
        BlockPos boatPos = this.blockPosition();

        if (level.dimension().equals(Level.NETHER) ||
                level.dimension().equals(Level.END)) {
            player.sendOverlayMessage(Component.literal("You cannot sleep in this dimension."));
            return;
        }

        if (hasSolidSupportOrContact()) {
            player.sendOverlayMessage(
                    Component.literal("You can only sleep while floating or suspended."));
            return;
        }

        if (!com.terrainlab.season.SolarTime.isBedTime(level)) {
            player.sendOverlayMessage(Component.literal("You can only sleep at night."));
            return;
        }

        BlockPos footPos = boatPos.above();
        BlockPos headPos = boatPos.above().relative(Direction.NORTH);

        if (!isFreeForTempBed(footPos) || !isFreeForTempBed(headPos)) {
            player.sendOverlayMessage(Component.literal("There is no room to sleep here."));
            return;
        }

        BlockState footState = Blocks.BED.red().defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH)
                .setValue(BedBlock.PART, BedPart.FOOT)
                .setValue(BedBlock.OCCUPIED, false);

        BlockState headState = Blocks.BED.red().defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH)
                .setValue(BedBlock.PART, BedPart.HEAD)
                .setValue(BedBlock.OCCUPIED, false);

        level.setBlock(footPos, footState, 3);
        level.setBlock(headPos, headState, 3);

        tempBedPos = headPos;
        tempBedFootPos = footPos;

        player.snapTo(headPos.getX() + 0.5, headPos.getY(),
                headPos.getZ() + 0.5, player.getYRot(), player.getXRot());

        net.minecraft.world.level.block.AbstractBedBlock bedBlock =
                (net.minecraft.world.level.block.AbstractBedBlock) headState.getBlock();
        var result = player.startSleepInBed(bedBlock, headState, bedBlock.getBedRule(level, headPos), headPos);

        if (result.left().isPresent() &&
                result.left().get() == Player.BedSleepingProblem.NOT_SAFE) {
            level.setBlock(headPos,
                    headState.setValue(BedBlock.OCCUPIED, true), 3);
            player.startSleeping(headPos);
            result = com.mojang.datafixers.util.Either.right(
                    net.minecraft.util.Unit.INSTANCE);
        }

        if (result.left().isPresent()) {
            removeTempBed();
            sleepingPlayerUUID = null;
            player.sendOverlayMessage(Component.literal("Cannot sleep here: " +
                            result.left().get()));
        } else {
            isSleepingInBoat = true;
            sleepingPlayerUUID = player.getUUID();
            VehicleSleepGuard.protect(this);
            VehicleSleepGuard.protect(player);
            if (level instanceof ServerLevel serverLevel) {
                serverLevel.updateSleepingPlayerList();
            }
        }
    }

    /** Air, or this boat's own light from the previous tick. */
    private boolean isFreeForLight(BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        return state.isAir() || state.is(Blocks.LIGHT);
    }

    /** The temporary bed may only replace air or replaceable plants, never fluids or built blocks. */
    private boolean isFreeForTempBed(BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        return state.isAir() || (state.canBeReplaced() && state.getFluidState().isEmpty());
    }

    private void removeTempBed() {
        if (tempBedPos != null) {
            if (level().getBlockState(tempBedPos).is(Blocks.BED.red())) {
                level().setBlock(tempBedPos, Blocks.AIR.defaultBlockState(), 3);
            }
            tempBedPos = null;
        }
        if (tempBedFootPos != null) {
            if (level().getBlockState(tempBedFootPos).is(Blocks.BED.red())) {
                level().setBlock(tempBedFootPos, Blocks.AIR.defaultBlockState(), 3);
            }
            tempBedFootPos = null;
        }
    }
}
