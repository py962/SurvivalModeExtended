package com.terrainlab.event;

import com.terrainlab.TerrainLab;
import com.terrainlab.block.VoidGlassBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

/** A thrown trident smashes glass and glass panes and keeps flying, a little slower. */
@EventBusSubscriber(modid = TerrainLab.MODID)
public final class TridentGlassSmashHandler {

    private static final TagKey<Block> GLASS_BLOCKS = TagKey.create(Registries.BLOCK,
            Identifier.fromNamespaceAndPath("c", "glass_blocks"));
    private static final TagKey<Block> GLASS_PANES = TagKey.create(Registries.BLOCK,
            Identifier.fromNamespaceAndPath("c", "glass_panes"));
    private static final double SLOWDOWN = 0.8D;

    private TridentGlassSmashHandler() {
    }

    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        Entity trident = event.getProjectile();
        if (trident.getType() != EntityTypes.TRIDENT
                || !(trident.level() instanceof ServerLevel level)
                || event.getRayTraceResult().getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockHitResult hit = (BlockHitResult) event.getRayTraceResult();
        BlockState state = level.getBlockState(hit.getBlockPos());
        if (state.getBlock() instanceof VoidGlassBlock || !(state.is(GLASS_BLOCKS) || state.is(GLASS_PANES))) {
            return;
        }
        if (trident instanceof net.minecraft.world.entity.projectile.Projectile projectile
                && projectile.getOwner() instanceof Player player && !player.mayBuild()) {
            return;
        }
        level.destroyBlock(hit.getBlockPos(), false, trident);
        trident.setDeltaMovement(trident.getDeltaMovement().scale(SLOWDOWN));
        event.setCanceled(true);
    }
}
