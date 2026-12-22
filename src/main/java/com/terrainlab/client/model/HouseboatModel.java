package com.terrainlab.client.model;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.object.boat.AbstractBoatModel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

public class HouseboatModel extends AbstractBoatModel {

    public HouseboatModel(ModelPart root) {
        super(root);
    }

    public static LayerDefinition createHouseboatModel() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Hull bottom: 64 long, 48 wide.
        root.addOrReplaceChild("bottom",
                CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-32.0F, -24.0F, -3.0F, 64.0F, 48.0F, 3.0F),
                PartPose.offsetAndRotation(0.0F, 3.0F, 1.0F,
                        (float)(Math.PI / 2), 0.0F, 0.0F));

        root.addOrReplaceChild("back",
                CubeListBuilder.create().texOffs(0, 52)
                        .addBox(-24.0F, -7.0F, -1.0F, 48.0F, 6.0F, 2.0F),
                PartPose.offsetAndRotation(-32.0F, 4.0F, 0.0F,
                        0.0F, (float)(Math.PI * 3.0 / 2.0), 0.0F));

        root.addOrReplaceChild("front",
                CubeListBuilder.create().texOffs(0, 60)
                        .addBox(-24.0F, -7.0F, -1.0F, 48.0F, 6.0F, 2.0F),
                PartPose.offsetAndRotation(32.0F, 4.0F, 0.0F,
                        0.0F, (float)(Math.PI / 2), 0.0F));

        root.addOrReplaceChild("right",
                CubeListBuilder.create().texOffs(0, 68)
                        .addBox(-32.0F, -7.0F, -1.0F, 64.0F, 6.0F, 2.0F),
                PartPose.offsetAndRotation(0.0F, 4.0F, -24.0F,
                        0.0F, (float)Math.PI, 0.0F));

        root.addOrReplaceChild("left",
                CubeListBuilder.create().texOffs(0, 76)
                        .addBox(-32.0F, -7.0F, -1.0F, 64.0F, 6.0F, 2.0F),
                PartPose.offset(0.0F, 4.0F, 24.0F));

        root.addOrReplaceChild("left_paddle",
                CubeListBuilder.create().texOffs(0, 84)
                        .addBox(-1.0F, 0.0F, -5.0F, 2.0F, 2.0F, 18.0F)
                        .addBox(-1.001F, -3.0F, 8.0F, 1.0F, 6.0F, 7.0F),
                PartPose.offsetAndRotation(3.0F, -5.0F, 24.0F,
                        0.0F, 0.0F, (float)(Math.PI / 16)));

        root.addOrReplaceChild("right_paddle",
                CubeListBuilder.create().texOffs(0, 104)
                        .addBox(-1.0F, 0.0F, -5.0F, 2.0F, 2.0F, 18.0F)
                        .addBox(0.001F, -3.0F, 8.0F, 1.0F, 6.0F, 7.0F),
                PartPose.offsetAndRotation(3.0F, -5.0F, -24.0F,
                        0.0F, (float)Math.PI, (float)(Math.PI / 16)));

        // Mast, behind the seating position.
        root.addOrReplaceChild("mast",
                CubeListBuilder.create().texOffs(0, 124)
                        .addBox(-1.0F, -48.0F, -1.0F, 2.0F, 48.0F, 2.0F),
                PartPose.offset(0.0F, 4.0F, -8.0F));

        // Lantern hangs from a bracket beside the mast, clear of the riders.
        root.addOrReplaceChild("lantern_arm",
                CubeListBuilder.create().texOffs(64, 224)
                        .addBox(-1.0F, -2.0F, -12.0F, 2.0F, 2.0F, 12.0F),
                PartPose.offset(0.0F, -44.0F, -8.0F));

        root.addOrReplaceChild("lantern_chain",
                CubeListBuilder.create().texOffs(64, 128)
                        .addBox(-1.0F, 0.0F, -1.0F, 2.0F, 7.0F, 2.0F),
                PartPose.offset(0.0F, -44.0F, -18.0F));

        root.addOrReplaceChild("lantern_roof",
                CubeListBuilder.create().texOffs(64, 140)
                        .addBox(-3.0F, 0.0F, -3.0F, 6.0F, 1.0F, 6.0F),
                PartPose.offset(0.0F, -38.0F, -18.0F));

        root.addOrReplaceChild("lantern_top",
                CubeListBuilder.create().texOffs(64, 150)
                        .addBox(-4.0F, 0.0F, -4.0F, 8.0F, 1.0F, 8.0F),
                PartPose.offset(0.0F, -37.0F, -18.0F));

        root.addOrReplaceChild("lantern_body",
                CubeListBuilder.create().texOffs(64, 162)
                        .addBox(-3.0F, 0.0F, -3.0F, 6.0F, 8.0F, 6.0F),
                PartPose.offset(0.0F, -36.0F, -18.0F));

        root.addOrReplaceChild("lantern_posts",
                CubeListBuilder.create().texOffs(64, 180)
                        .addBox(-3.5F, 0.0F, -3.5F, 1.0F, 8.0F, 1.0F)
                        .texOffs(80, 180)
                        .addBox(2.5F, 0.0F, -3.5F, 1.0F, 8.0F, 1.0F)
                        .texOffs(96, 180)
                        .addBox(-3.5F, 0.0F, 2.5F, 1.0F, 8.0F, 1.0F)
                        .texOffs(112, 180)
                        .addBox(2.5F, 0.0F, 2.5F, 1.0F, 8.0F, 1.0F),
                PartPose.offset(0.0F, -36.0F, -18.0F));

        root.addOrReplaceChild("lantern_flame",
                CubeListBuilder.create().texOffs(64, 192)
                        .addBox(-1.0F, 2.0F, -1.0F, 2.0F, 4.0F, 2.0F),
                PartPose.offset(0.0F, -36.0F, -18.0F));

        root.addOrReplaceChild("lantern_base",
                CubeListBuilder.create().texOffs(64, 200)
                        .addBox(-4.0F, 0.0F, -4.0F, 8.0F, 1.0F, 8.0F),
                PartPose.offset(0.0F, -28.0F, -18.0F));

        root.addOrReplaceChild("lantern_foot",
                CubeListBuilder.create().texOffs(64, 212)
                        .addBox(-2.0F, 0.0F, -2.0F, 4.0F, 1.0F, 4.0F),
                PartPose.offset(0.0F, -27.0F, -18.0F));

        // Bed runs across the hull, head against the right-hand side.
        root.addOrReplaceChild("bed_base",
                CubeListBuilder.create().texOffs(256, 48)
                        .addBox(-8.0F, 1.0F, -22.0F, 16.0F, 2.0F, 44.0F),
                PartPose.offset(-20.0F, 0.0F, 0.0F));

        root.addOrReplaceChild("bed_mattress",
                CubeListBuilder.create().texOffs(256, 96)
                        .addBox(-7.0F, -2.0F, -21.0F, 14.0F, 3.0F, 41.0F),
                PartPose.offset(-20.0F, 0.0F, 0.0F));

        root.addOrReplaceChild("bed_pillow",
                CubeListBuilder.create().texOffs(256, 142)
                        .addBox(-6.0F, -4.0F, -20.0F, 12.0F, 2.0F, 8.0F),
                PartPose.offset(-20.0F, 0.0F, 0.0F));

        root.addOrReplaceChild("bed_headboard",
                CubeListBuilder.create().texOffs(310, 142)
                        .addBox(-8.0F, -6.0F, -23.0F, 16.0F, 10.0F, 2.0F),
                PartPose.offset(-20.0F, 0.0F, 0.0F));

        root.addOrReplaceChild("bed_footboard",
                CubeListBuilder.create().texOffs(360, 142)
                        .addBox(-8.0F, -3.0F, 20.0F, 16.0F, 6.0F, 2.0F),
                PartPose.offset(-20.0F, 0.0F, 0.0F));

        // Low rail fence along the sides and stern, open at the oarlocks.
        root.addOrReplaceChild("fence",
                CubeListBuilder.create().texOffs(128, 128)
                        .addBox(-33.0F, -8.0F, -12.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-33.0F, -8.0F, -1.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-33.0F, -8.0F, 10.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-33.0F, -8.0F, -25.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-33.0F, -8.0F, 23.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-32.75F, -7.5F, -24.0F, 1.5F, 1.5F, 48.0F)
                        .addBox(-32.75F, -5.0F, -24.0F, 1.5F, 1.5F, 48.0F)
                        .addBox(-31.0F, -8.0F, -25.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-19.0F, -8.0F, -25.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-7.0F, -8.0F, -25.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(13.0F, -8.0F, -25.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(21.0F, -8.0F, -25.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(29.0F, -8.0F, -25.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-31.0F, -7.5F, -24.75F, 26.0F, 1.5F, 1.5F)
                        .addBox(-31.0F, -5.0F, -24.75F, 26.0F, 1.5F, 1.5F)
                        .addBox(13.0F, -7.5F, -24.75F, 18.0F, 1.5F, 1.5F)
                        .addBox(13.0F, -5.0F, -24.75F, 18.0F, 1.5F, 1.5F)
                        .addBox(-31.0F, -8.0F, 23.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-19.0F, -8.0F, 23.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-7.0F, -8.0F, 23.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(13.0F, -8.0F, 23.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(21.0F, -8.0F, 23.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(29.0F, -8.0F, 23.0F, 2.0F, 5.0F, 2.0F)
                        .addBox(-31.0F, -7.5F, 23.25F, 26.0F, 1.5F, 1.5F)
                        .addBox(-31.0F, -5.0F, 23.25F, 26.0F, 1.5F, 1.5F)
                        .addBox(13.0F, -7.5F, 23.25F, 18.0F, 1.5F, 1.5F)
                        .addBox(13.0F, -5.0F, 23.25F, 18.0F, 1.5F, 1.5F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 512, 256);
    }

    public static LayerDefinition createWaterPatch() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("water_patch",
                CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-32.0F, -24.0F, -3.0F, 64.0F, 48.0F, 3.0F),
                PartPose.offsetAndRotation(0.0F, -3.0F, 1.0F,
                        (float)(Math.PI / 2), 0.0F, 0.0F));
        return LayerDefinition.create(mesh, 0, 0);
    }
}
