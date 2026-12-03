package io.github.knap43.township.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * The player model with every outer skin layer built into the part it covers: the hat into the
 * head, the jacket into the body, sleeves into the arms and trouser legs into the legs. Whatever
 * moves a limb, vanilla or another mod's animations, then carries its hair and clothing with it.
 * The separate overlay parts that {@link PlayerModel} expects are kept, but empty, so the skin
 * customisation toggles for those layers no longer hide anything. Used for villagers and players.
 */
final class VillagerMesh {
    private static final CubeDeformation HAT = new CubeDeformation(0.5F);
    private static final CubeDeformation CLOTH = new CubeDeformation(0.25F);

    private VillagerMesh() {
    }

    static LayerDefinition create(boolean slim) {
        MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, slim);
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8)
                .texOffs(32, 0).addBox(-4, -8, -4, 8, 8, 8, HAT), PartPose.ZERO);
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(16, 16).addBox(-4, 0, -2, 8, 12, 4)
                .texOffs(16, 32).addBox(-4, 0, -2, 8, 12, 4, CLOTH), PartPose.ZERO);
        int arm = slim ? 3 : 4;
        float armY = slim ? 2.5F : 2.0F;
        root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(40, 16).addBox(-arm + 1, -2, -2, arm, 12, 4)
                .texOffs(40, 32).addBox(-arm + 1, -2, -2, arm, 12, 4, CLOTH), PartPose.offset(-5, armY, 0));
        root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(32, 48).addBox(-1, -2, -2, arm, 12, 4)
                .texOffs(48, 48).addBox(-1, -2, -2, arm, 12, 4, CLOTH), PartPose.offset(5, armY, 0));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(0, 16).addBox(-2, 0, -2, 4, 12, 4)
                .texOffs(0, 32).addBox(-2, 0, -2, 4, 12, 4, CLOTH), PartPose.offset(-1.9F, 12, 0));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(16, 48).addBox(-2, 0, -2, 4, 12, 4)
                .texOffs(0, 48).addBox(-2, 0, -2, 4, 12, 4, CLOTH), PartPose.offset(1.9F, 12, 0));
        for (String overlay : new String[]{"hat", "jacket", "right_sleeve", "left_sleeve", "right_pants", "left_pants"}) {
            root.addOrReplaceChild(overlay, CubeListBuilder.create(), PartPose.ZERO);
        }
        return LayerDefinition.create(mesh, 64, 64);
    }
}
