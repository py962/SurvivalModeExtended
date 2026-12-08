package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.item.ShieldDefinitions;
import com.terrainlab.item.ShieldStats;
import com.terrainlab.registry.ModItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.hurtingprojectile.DragonFireball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wood-shield behaviour the blocks_attacks component cannot express: knockback from blocked
 * attacks, thorns, autoblock, magic ward, fire immunity, evoker fangs, and the lightness
 * energy drain hook used by PlayerEnergySystem.
 */
public final class ShieldCombatEvents {

    private ShieldCombatEvents() {}

    /** Net push from a fully blocked melee hit in vanilla 1.21.11 (block pull, then hit knockback). */
    private static final double BLOCKED_MELEE_PUSH = 0.15;

    /** Push from a blocked projectile in vanilla 1.21.11. */
    private static final double BLOCKED_PROJECTILE_PUSH = 0.4;

    /** Vertical hop from a blocked hit on the ground in vanilla. */
    private static final double BLOCKED_HOP = 0.4;

    /** Furthest shooter a reflected projectile is aimed back at; beyond it, it just reverses. */
    private static final double REFLECT_AIM_RANGE = 64.0;

    /** Share of a Warden's sonic boom a Magic 4 shield stops. */
    private static final float SONIC_BOOM_WARD = 0.5f;

    /** Entity -> game time its autoblock is ready again. */
    private static final Map<UUID, Long> autoBlockReadyTick =
            new ConcurrentHashMap<>();

    /** Defender -> game time of its last blocked hit; vanilla's knockback that tick is replaced. */
    private static final Map<LivingEntity, Long> lastBlockTick =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** Victim -> last non-magic hit that dealt damage; effects that hit carries are not warded. */
    private static final Map<LivingEntity, LandedHit> lastLandedHit =
            Collections.synchronizedMap(new WeakHashMap<>());

    private record LandedHit(long tick, Entity cause, Entity direct) {}

    /** Holder -> the splash or cloud a lowered Magic 4 shield autoblocked, so all of it is stopped that tick. */
    private static final Map<LivingEntity, LandedHit> lastPotionBlock =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static boolean reapplyingEffect;

    private static volatile Map<Item, ShieldStats> statsByItem;

    private static Map<Item, ShieldStats> statsByItem() {
        if (statsByItem == null) {
            synchronized (ShieldCombatEvents.class) {
                if (statsByItem == null) {
                    Map<Item, ShieldStats> map = new IdentityHashMap<>();

                    for (ShieldStats stats : ShieldDefinitions.ALL) {
                        var deferredItem = ModItems.SHIELD_ITEMS.get(stats.id());

                        if (deferredItem == null) {
                            TerrainLab.LOGGER.error(
                                    "Missing shield item registration for ShieldStats ID: {}",
                                    stats.id()
                            );
                            continue;
                        }

                        Item item = deferredItem.get();
                        map.put(item, stats);
                    }

                    statsByItem = map;
                }
            }
        }

        return statsByItem;
    }

    private static ShieldStats statsFor(ItemStack stack) {
        return stack.isEmpty() ? null : statsFor(stack.getItem());
    }

    private static ShieldStats statsFor(Item item) {
        return statsByItem().get(item);
    }

    private static boolean isBlockingWithShield(LivingEntity entity) {
        return entity.isUsingItem() && statsFor(entity.getUseItem()) != null;
    }

    private static ShieldStats raisedStats(LivingEntity entity) {
        return entity.isUsingItem() ? statsFor(entity.getUseItem()) : null;
    }

    /**
     * Client rendering helper. Suppresses visible fire while a shield with
     * a positive fire-immunity rating is actively raised.
     *
     * This does not clear fire ticks or change actual fire damage.
     */
    public static boolean shouldSuppressBurningVisual(LivingEntity entity) {
        if (!isBlockingWithShield(entity)) {
            return false;
        }

        ShieldStats stats = statsFor(entity.getUseItem());
        return stats != null && stats.fireImmunityFraction() > 0.0f;
    }

    /** Vanilla's knockback from a blocked hit is replaced by the push applied in onShieldBlock. */
    @SubscribeEvent
    public static void onKnockback(LivingKnockBackEvent event) {
        LivingEntity entity = event.getEntity();
        Long tick = lastBlockTick.get(entity);

        if (tick != null && tick == entity.level().getGameTime()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        DamageSource source = event.getSource();

        if (source.is(DamageTypes.SONIC_BOOM)) {
            wardSonicBoom(event, entity, source);
            return;
        }

        if (source.getDirectEntity() instanceof EvokerFangs fangs) {
            if (tryBlockFangs(entity, fangs)) {
                event.setCanceled(true);
                return;
            }
        } else {
            float warded = magicDamageWard(entity, source);
            if (warded > 0.0f) {
                event.setAmount(event.getAmount() * (1.0f - warded));
                if (warded >= 1.0f) {
                    return;
                }
            }
        }

        if (isBlockingWithShield(entity)) {
            applyFireImmunity(event, entity, source);
            return;
        }

        // A crouching melee attacker slips past autoblock as well as a raised shield.
        if (ShieldBypass.isCrouchBypass(source, entity)) {
            return;
        }

        tryAutoBlock(event, entity, source);
    }

    /** Magic 4 halves a Warden's sonic boom, raised within Cover or by autoblock; the shield takes the wear. */
    private static void wardSonicBoom(LivingIncomingDamageEvent event, LivingEntity entity, DamageSource source) {
        Entity warden = source.getEntity();
        ShieldStats raised = raisedStats(entity);
        InteractionHand hand;
        if (raised != null) {
            hand = raised.magic() >= 4 && warden != null && covers(entity, raised, warden.position())
                    ? entity.getUsedItemHand()
                    : null;
        } else {
            hand = tryMagicAutoBlock(entity);
        }
        if (hand == null) {
            return;
        }
        float blocked = event.getAmount() * SONIC_BOOM_WARD;
        event.setAmount(event.getAmount() - blocked);
        entity.getItemInHand(hand).hurtAndBreak(1 + Mth.floor(blocked), entity, hand);
    }

    @SubscribeEvent
    public static void onDamagePost(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (event.getHealthDamage() <= 0.0f || isMagicDamageType(source)) {
            return;
        }

        LivingEntity entity = event.getEntity();
        lastLandedHit.put(entity, new LandedHit(
                entity.level().getGameTime(),
                source.getEntity(),
                source.getDirectEntity()
        ));
    }

    /**
     * A raised shield's block replaces vanilla's knockback with a push scaled by the knockback rating,
     * and a blocked melee hit deals thorns damage and shoves the attacker. Autoblocks never reach this
     * event; crouch-bypassed hits are already unblocked by {@link ShieldBypass} at HIGHEST priority.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onShieldBlock(LivingShieldBlockEvent event) {
        if (!event.getBlocked() || event.getBlockedDamage() <= 0.0f) {
            return;
        }

        LivingEntity blocker = event.getEntity();
        if (blocker.level().isClientSide() || !isBlockingWithShield(blocker)) {
            return;
        }

        DamageSource source = event.getDamageSource();

        // Explosion push is handled in onExplosionKnockback.
        if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypes.THORNS)) {
            return;
        }

        ShieldStats stats = statsFor(blocker.getUseItem());
        if (stats == null) {
            return;
        }

        pushBlocker(blocker, source, stats);
        lastBlockTick.put(blocker, blocker.level().getGameTime());

        if (!(source.getEntity() instanceof LivingEntity attacker)
                || source.getDirectEntity() != attacker
                || attacker == blocker
                || attacker.distanceToSqr(blocker) > 36.0) {
            return;
        }

        float thorns = stats.thornsDamage();
        if (thorns > 0.0f && blocker.level() instanceof ServerLevel serverLevel) {
            attacker.hurtServer(serverLevel, blocker.damageSources().thorns(blocker), thorns);
        }

        float strength = stats.bashStrength();
        if (strength <= 0.0f) {
            return;
        }

        attacker.knockback(
                strength,
                blocker.getX() - attacker.getX(),
                blocker.getZ() - attacker.getZ(),
                attacker.damageSources().mobAttack(blocker),
                event.getBlockedDamage()
        );
        attacker.needsSync = true;
    }

    /** Vanilla 1.21.11's blocked-hit push, scaled by the knockback rating. */
    private static void pushBlocker(LivingEntity blocker, DamageSource source, ShieldStats stats) {
        float scale = stats.knockbackMultiplier();
        if (scale <= 0.0f || source.is(DamageTypeTags.NO_KNOCKBACK)) {
            return;
        }

        double xd;
        double zd;
        double push;

        if (source.getDirectEntity() instanceof Projectile projectile) {
            Vec3 motion = projectile.getDeltaMovement();
            xd = -motion.x;
            zd = -motion.z;
            push = BLOCKED_PROJECTILE_PUSH;
        } else if (source.getSourcePosition() != null) {
            xd = source.getSourcePosition().x - blocker.getX();
            zd = source.getSourcePosition().z - blocker.getZ();
            push = BLOCKED_MELEE_PUSH;
        } else {
            return;
        }

        pushBlocker(blocker, push, xd, zd, scale, source);
    }

    private static void pushBlocker(LivingEntity blocker, double push, double xd, double zd, float scale, DamageSource source) {
        blocker.knockback(push * scale, xd, zd, source, 0.0f);

        if (blocker.onGround()) {
            double resistance = blocker.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            double hop = Math.min(BLOCKED_HOP, BLOCKED_HOP * scale) * (1.0 - resistance);
            if (hop > 0.0) {
                Vec3 movement = blocker.getDeltaMovement();
                blocker.setDeltaMovement(movement.x, hop, movement.z);
            }
        }
        blocker.needsSync = true;
    }

    /** Evoker fangs are a physical attack: a raised shield blocks them within its cover. */
    private static boolean tryBlockFangs(LivingEntity entity, EvokerFangs fangs) {
        if (!entity.isBlocking()) {
            return false;
        }

        ShieldStats stats = statsFor(entity.getUseItem());
        if (stats == null || !covers(entity, stats, fangs.position())) {
            return false;
        }

        entity.getUseItem().hurtAndBreak(
                ShieldStats.ITEM_DAMAGE_PER_BLOCK,
                entity,
                entity.getUsedItemHand()
        );
        playBlockSound(entity);
        return true;
    }

    /**
     * Knockback 3 and 4: a raised shield sends a projectile it blocks back at the shooter, at half
     * and full speed. Homing, piercing, magic and utility projectiles keep vanilla's block.
     */
    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (projectile.level().isClientSide()
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity blocker)
                || !blocker.isBlocking()
                || !isReflectable(projectile)) {
            return;
        }

        ShieldStats stats = statsFor(blocker.getUseItem());
        Entity shooter = projectile.getOwner();
        if (stats == null
                || stats.knockback() < 3
                || shooter == blocker
                || !covers(blocker, stats, projectile.position())) {
            return;
        }

        event.setCanceled(true);

        Vec3 incoming = projectile.getDeltaMovement();
        double speed = incoming.length() * (stats.knockback() >= 4 ? 1.0 : 0.5);
        Vec3 direction = reflectDirection(projectile, shooter, incoming, speed);

        projectile.setDeltaMovement(direction.scale(speed));
        if (projectile instanceof AbstractArrow) {
            // The arrow stops on the blocker's hitbox; move it clear so it can't hit them next tick.
            projectile.setPos(projectile.position().add(direction.scale(0.5)));
        }
        // A trident keeps its thrower so loyalty and pickup still belong to them.
        if (!(projectile instanceof ThrownTrident)) {
            projectile.setOwner(blocker);
        }
        projectile.needsSync = true;

        blocker.getUseItem().hurtAndBreak(
                ShieldStats.ITEM_DAMAGE_PER_BLOCK,
                blocker,
                blocker.getUsedItemHand()
        );
        playBlockSound(blocker);
        pushBlocker(blocker, BLOCKED_PROJECTILE_PUSH, -incoming.x, -incoming.z, stats.knockbackMultiplier(), blocker.damageSources().generic());
    }

    private static boolean isReflectable(Projectile projectile) {
        return !(projectile instanceof AbstractThrownPotion
                || projectile instanceof ThrownExperienceBottle
                || projectile instanceof ThrownEnderpearl
                || projectile instanceof FishingHook
                || projectile instanceof FireworkRocketEntity
                || projectile instanceof DragonFireball
                || projectile instanceof ShulkerBullet
                || projectile instanceof AbstractArrow arrow && arrow.getPierceLevel() > 0);
    }

    /** Toward the shooter's body, lifted to allow for gravity; straight back if there's no shooter in range. */
    private static Vec3 reflectDirection(Projectile projectile, Entity shooter, Vec3 incoming, double speed) {
        if (shooter != null
                && shooter.isAlive()
                && shooter.level() == projectile.level()
                && shooter.distanceToSqr(projectile) <= REFLECT_AIM_RANGE * REFLECT_AIM_RANGE) {
            Vec3 aim = shooter.getBoundingBox().getCenter().subtract(projectile.position());
            double distance = aim.length();
            if (distance > 1.0E-4 && speed > 1.0E-4) {
                double ticks = distance / speed;
                double lift = Math.min(0.5 * projectile.getGravity() * ticks * ticks, distance * 0.5);
                return aim.add(0.0, lift, 0.0).normalize();
            }
        }
        return incoming.lengthSqr() > 1.0E-7 ? incoming.reverse().normalize() : Vec3.ZERO;
    }

    private static void playBlockSound(LivingEntity entity) {
        entity.level().playSound(
                null,
                entity.getX(),
                entity.getY(),
                entity.getZ(),
                SoundEvents.SHIELD_BLOCK,
                entity.getSoundSource(),
                1.0F,
                0.8F + entity.getRandom().nextFloat() * 0.4F
        );
    }

    /**
     * Extra energy drained this tick by the shield the player is raising.
     * Returns 0 when not raising a wood shield.
     */
    public static float raisedShieldEnergyDrain(ServerPlayer player) {
        if (!player.isUsingItem()) {
            return 0.0f;
        }

        ShieldStats stats = statsFor(player.getUseItem());
        return stats == null ? 0.0f : stats.raisedEnergyDrainPerTick();
    }

    @SubscribeEvent
    public static void onPlayerTickFireImmunity(PlayerTickEvent.Post event) {
        LivingEntity player = event.getEntity();

        if (player.level().isClientSide()
                || player.getRemainingFireTicks() <= 0
                || !isBlockingWithShield(player)) {
            return;
        }

        ShieldStats stats = statsFor(player.getUseItem());
        if (stats != null && stats.fireImmunityFraction() >= 1.0f) {
            player.clearFire();
        }
    }

    /** Ticks of Slow Falling granted per refresh while the bamboo shield is raised. */
    private static final int PARACHUTE_DURATION_TICKS = 5;

    /**
     * Bamboo shield only: while raised it acts as a parachute, giving Slow Falling.
     */
    @SubscribeEvent
    public static void onPlayerTickBambooParachute(PlayerTickEvent.Post event) {
        LivingEntity player = event.getEntity();

        if (player.level().isClientSide()
                || !player.isBlocking()
                || !player.getUseItem().is(ModItems.SHIELD_ITEMS.get("bamboo_shield").get())) {
            return;
        }

        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                net.minecraft.world.effect.MobEffects.SLOW_FALLING,
                PARACHUTE_DURATION_TICKS,
                0,
                true,
                false,
                true
        ));
    }

    private static void applyFireImmunity(
            LivingIncomingDamageEvent event,
            LivingEntity entity,
            DamageSource source) {

        if (!isFireDamage(source)) {
            return;
        }

        ShieldStats stats = statsFor(entity.getUseItem());
        if (stats == null) {
            return;
        }

        float immunity = stats.fireImmunityFraction();
        if (immunity <= 0.0f) {
            return;
        }

        event.setAmount(Math.max(0.0f, event.getAmount() * (1.0f - immunity)));

        if (immunity >= 1.0f) {
            entity.clearFire();
        }
    }

    private static void tryAutoBlock(
            LivingIncomingDamageEvent event,
            LivingEntity entity,
            DamageSource source) {

        if (source.is(DamageTypeTags.BYPASSES_SHIELD)
                && !(source.getDirectEntity() instanceof EvokerFangs)) {
            return;
        }

        boolean physicalDamage = source.getDirectEntity() instanceof EvokerFangs
                || (!isMagicDamageType(source)
                && (source.is(DamageTypeTags.IS_PROJECTILE)
                || source.is(DamageTypeTags.IS_PLAYER_ATTACK)
                || source.getEntity() instanceof LivingEntity));

        if (!physicalDamage || isOnAutoBlockCooldown(entity)) {
            return;
        }

        // With a shield in each hand, the one with the shorter cooldown blocks.
        InteractionHand blockingHand = null;
        int cooldown = Integer.MAX_VALUE;

        for (InteractionHand hand : InteractionHand.values()) {
            ShieldStats stats = statsFor(entity.getItemInHand(hand));
            if (stats == null) {
                continue;
            }

            int ticks = stats.autoBlockCooldownTicks();
            if (ticks > 0 && ticks < cooldown) {
                cooldown = ticks;
                blockingHand = hand;
            }
        }

        if (blockingHand == null) {
            return;
        }

        // Cancelled rather than zeroed, so the hit's poison, fire or knockback never applies and arrows bounce off.
        event.setCanceled(true);
        int cleave = CleaveShieldHandler.extraShieldDamage(entity, source);
        if (cleave > 0) {
            entity.getItemInHand(blockingHand).hurtAndBreak(cleave, entity, blockingHand);
        }
        autoBlockReadyTick.put(entity.getUUID(), entity.level().getGameTime() + cooldown);
        showAutoBlock(entity, blockingHand);
    }

    /**
     * Attempts to autoblock a splash-potion or area-effect-cloud application.
     * Only a lowered Magic 4 shield with a positive Autoblock rating qualifies.
     * This shares the normal autoblock cooldown and visual feedback.
     */
    private static boolean autoBlockSplashOrCloud(LivingEntity entity, Entity potion) {
        if (isBlockingWithShield(entity)) {
            return false;
        }
        long now = entity.level().getGameTime();
        // A splash or cloud applies its damage and every effect in the same tick: one autoblock stops it all.
        LandedHit blocked = lastPotionBlock.get(entity);
        if (blocked != null && blocked.tick() == now && blocked.direct() == potion) {
            return true;
        }
        if (tryMagicAutoBlock(entity) == null) {
            return false;
        }
        lastPotionBlock.put(entity, new LandedHit(now, null, potion));
        return true;
    }

    /** Autoblock by a lowered Magic 4 shield (splashes, clouds, lasers, sonic booms); returns the hand, or null. */
    private static InteractionHand tryMagicAutoBlock(LivingEntity entity) {
        if (isOnAutoBlockCooldown(entity)) {
            return null;
        }

        InteractionHand blockingHand = null;
        int cooldown = Integer.MAX_VALUE;

        for (InteractionHand hand : InteractionHand.values()) {
            ShieldStats stats = statsFor(entity.getItemInHand(hand));
            if (stats == null || !stats.magicWardWhileLowered()) {
                continue;
            }

            int ticks = stats.autoBlockCooldownTicks();
            if (ticks > 0 && ticks < cooldown) {
                cooldown = ticks;
                blockingHand = hand;
            }
        }

        if (blockingHand == null) {
            return null;
        }

        autoBlockReadyTick.put(
                entity.getUUID(),
                entity.level().getGameTime() + cooldown
        );
        showAutoBlock(entity, blockingHand);
        return blockingHand;
    }

    private static void showAutoBlock(LivingEntity entity, InteractionHand hand) {
        entity.level().playSound(
                null,
                entity.getX(),
                entity.getY(),
                entity.getZ(),
                SoundEvents.SHIELD_BLOCK,
                entity.getSoundSource(),
                1.0F,
                0.8F + entity.getRandom().nextFloat() * 0.4F
        );

        if (!entity.level().isClientSide()) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                    entity,
                    new com.terrainlab.network.ShieldAutoBlockPacket(
                            entity.getId(),
                            hand == InteractionHand.MAIN_HAND
                    )
            );
        }
    }

    /**
     * Raised shields ward potion and cloud effects according to their Magic rating.
     * A lowered Magic 4 shield instead autoblocks a splash or cloud, including
     * dragon's breath, once per autoblock cooldown, so lingering clouds call for
     * raising the shield. An effect carried by a hit that landed (a bite, a blade,
     * an arrow) is not warded.
     */
    @SubscribeEvent
    public static void onMobEffectApplicable(MobEffectEvent.Applicable event) {
        if (reapplyingEffect || !(event.getEntity() instanceof LivingEntity entity)) {
            return;
        }

        Entity source = event.getEffectSource();
        if (source == null || source == entity || landedHitFrom(entity, source)) {
            return;
        }

        boolean potionOrCloud = source instanceof AbstractThrownPotion
                || source instanceof AreaEffectCloud;

        if (potionOrCloud && autoBlockSplashOrCloud(entity, source)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            return;
        }

        // Magic duration protection applies only while a custom shield is raised.
        // Lowered Magic 4 protection is handled by the autoblock above.
        MobEffectInstance effect = event.getEffectInstance();
        float warded = raisedPotionEffectWard(entity);
        if (warded <= 0.0f || (warded < 1.0f && effect.isInfiniteDuration())) {
            return;
        }

        event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);

        int duration = Math.round(effect.getDuration() * (1.0f - warded));
        if (duration <= 0) {
            return;
        }

        reapplyingEffect = true;
        try {
            entity.addEffect(new MobEffectInstance(
                    effect.getEffect(),
                    duration,
                    effect.getAmplifier(),
                    effect.isAmbient(),
                    effect.isVisible(),
                    effect.showIcon()
            ), source);
        } finally {
            reapplyingEffect = false;
        }
    }

    private static boolean landedHitFrom(LivingEntity entity, Entity source) {
        LandedHit hit = lastLandedHit.get(entity);
        return hit != null
                && hit.tick() == entity.level().getGameTime()
                && (hit.cause() == source || hit.direct() == source);
    }

    /**
     * Share of magic damage warded: guardian lasers within cover, and potions, clouds and dragon's
     * breath, by the Magic rating while raised, or wholly by a lowered Magic 4 autoblock.
     */
    private static float magicDamageWard(LivingEntity entity, DamageSource source) {
        Entity direct = source.getDirectEntity();

        if (direct instanceof Guardian guardian && isMagicDamageType(source)) {
            ShieldStats raised = raisedStats(entity);
            if (raised == null) {
                return tryMagicAutoBlock(entity) != null ? 1.0f : 0.0f;
            }
            return covers(entity, raised, guardian.position())
                    ? raised.magicWardFraction()
                    : 0.0f;
        }

        boolean potion = source.is(DamageTypes.DRAGON_BREATH)
                || (isMagicDamageType(source)
                && (direct instanceof AbstractThrownPotion || direct instanceof AreaEffectCloud));

        if (!potion || source.getEntity() == entity) {
            return 0.0f;
        }
        ShieldStats raised = raisedStats(entity);
        if (raised != null) {
            return raised.magicWardFraction();
        }
        return autoBlockSplashOrCloud(entity, direct) ? 1.0f : 0.0f;
    }

    /** Magic ward applied to potion and cloud effects while a custom shield is raised. */
    private static float raisedPotionEffectWard(LivingEntity entity) {
        ShieldStats raised = raisedStats(entity);
        return raised == null ? 0.0f : raised.magicWardFraction();
    }

    /** Knockback rating scales the push of an explosion the raised shield covers. */
    @SubscribeEvent
    public static void onExplosionKnockback(ExplosionKnockbackEvent event) {
        if (!(event.getAffectedEntity() instanceof LivingEntity living)
                || !living.isBlocking()
                || !isBlockingWithShield(living)) {
            return;
        }

        ShieldStats stats = statsFor(living.getUseItem());
        if (stats == null || !covers(living, stats, event.getExplosion().center())) {
            return;
        }

        event.setKnockbackVelocity(event.getKnockbackVelocity().scale(stats.knockbackMultiplier()));
    }

    /**
     * Scale on a direct push from pos (the dragon's wing swipe): the knockback rating while raised and
     * within cover, otherwise 1.
     */
    public static double pushScale(LivingEntity entity, Vec3 pos) {
        if (!entity.isBlocking()) {
            return 1.0;
        }

        ShieldStats stats = statsFor(entity.getUseItem());
        return stats != null && covers(entity, stats, pos) ? stats.knockbackMultiplier() : 1.0;
    }

    /**
     * Whether a raised shield's cover includes pos, measuring the horizontal angle from the head's
     * facing as vanilla's shield blocking does.
     */
    private static boolean covers(LivingEntity entity, ShieldStats stats, Vec3 pos) {
        float halfAngle = stats.coverHalfAngleDegrees();
        if (halfAngle >= 180.0f) {
            return true;
        }
        if (pos == null) {
            return false;
        }

        double dx = pos.x - entity.getX();
        double dz = pos.z - entity.getZ();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4) {
            return true;
        }

        double yaw = Math.toRadians(entity.getYHeadRot());
        double facingX = -Math.sin(yaw);
        double facingZ = Math.cos(yaw);
        double dot = (dx * facingX + dz * facingZ) / length;
        double angleDegrees = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));

        return angleDegrees <= halfAngle;
    }

    private static boolean isMagicDamageType(DamageSource source) {
        return source.is(DamageTypes.MAGIC)
                || source.is(DamageTypes.INDIRECT_MAGIC);
    }

    private static boolean isFireDamage(DamageSource source) {
        return source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypes.FIREBALL)
                || source.is(DamageTypes.UNATTRIBUTED_FIREBALL);
    }

    private static boolean isOnAutoBlockCooldown(LivingEntity entity) {
        Long ready = autoBlockReadyTick.get(entity.getUUID());

        return ready != null && entity.level().getGameTime() < ready;
    }
}
