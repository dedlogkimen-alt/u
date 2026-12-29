package com.example.hammermod;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;

public class HammerRenderer extends EntityRenderer<HammerEntity> {
    public HammerRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(HammerEntity entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffer, int light) {
        int x = entity.isAlongX() ? 1 : 0;
        int z = 1 - x;
        for (int i = -1; i <= 1; i++) {
            block(entity.getPart(i + 1), i * x, 0, i * z, pose, buffer, light);
        }
        block(entity.getPart(3), 0, 1, 0, pose, buffer, light);
        block(entity.getPart(4), 0, 2, 0, pose, buffer, light);
        super.render(entity, yaw, partialTick, pose, buffer, light);
    }

    private void block(BlockState state, int x, int y, int z, PoseStack pose,
                       MultiBufferSource buffer, int light) {
        pose.pushPose();
        pose.translate(x - 0.5, y, z - 0.5);
        Minecraft.getInstance().getBlockRenderer()
                .renderSingleBlock(state, pose, buffer, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(HammerEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
