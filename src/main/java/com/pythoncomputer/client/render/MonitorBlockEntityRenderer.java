package com.pythoncomputer.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.pythoncomputer.block.MonitorBlock;
import com.pythoncomputer.blockentity.MonitorBlockEntity;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

public class MonitorBlockEntityRenderer implements BlockEntityRenderer<MonitorBlockEntity> {
    private final Font font;

    public MonitorBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
        this.font = ctx.getFont();
    }

    @Override
    public void render(MonitorBlockEntity be, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        Direction facing = be.getBlockState().hasProperty(MonitorBlock.FACING)
                ? be.getBlockState().getValue(MonitorBlock.FACING)
                : Direction.NORTH;

        poseStack.pushPose();
        // Move to center of block
        poseStack.translate(0.5, 0.5, 0.5);

        // Rotate so +Z points out of the monitor's front face
        float yRot = switch (facing) {
            case NORTH -> 180.0F;
            case SOUTH -> 0.0F;
            case WEST -> 270.0F;
            case EAST -> 90.0F;
            default -> 0.0F;
        };
        poseStack.mulPose(Axis.YP.rotationDegrees(yRot));

        // Move to just in front of the front face (+Z = 0.502) and top-left of screen inset
        float inset = 1.5F / 16.0F; // 1.5px bezel around the 16px block
        float screenWidthWorld = 1.0F - inset * 2.0F;
        float screenHeightWorld = 1.0F - inset * 2.0F;

        poseStack.translate(-0.5F + inset, 0.5F - inset, 0.502F);
        // Flip Y so +Y goes downwards like 2D screen coordinates
        poseStack.scale(1.0F, -1.0F, 1.0F);

        int cols = MonitorBlockEntity.WIDTH;
        int rows = MonitorBlockEntity.HEIGHT;
        float cellW = screenWidthWorld / cols;
        float cellH = screenHeightWorld / rows;

        boolean powered = be.isPowered();

        // 1. Render cell backgrounds
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer bgVc = bufferSource.getBuffer(RenderType.textBackground());
        if (!powered) {
            drawQuad(bgVc, mat, 0, 0, screenWidthWorld, screenHeightWorld, 0xFF0A0D12);
        } else {
            for (int r = 0; r < rows; r++) {
                float y0 = r * cellH;
                float y1 = y0 + cellH;
                int c = 0;
                while (c < cols) {
                    int bg = be.getBgAt(c, r);
                    int runEnd = c + 1;
                    while (runEnd < cols && be.getBgAt(runEnd, r) == bg) {
                        runEnd++;
                    }
                    drawQuad(bgVc, mat, c * cellW, y0, runEnd * cellW, y1, 0xFF000000 | bg);
                    c = runEnd;
                }
            }
        }

        // 2. Render text slightly in front of background to avoid z-fighting
        poseStack.translate(0.0F, 0.0F, 0.001F);

        if (!powered) {
            float textScale = cellH / 10.0F;
            poseStack.pushPose();
            poseStack.translate(screenWidthWorld * 0.25F, screenHeightWorld * 0.45F, 0.0F);
            poseStack.scale(textScale, textScale, 1.0F);
            font.drawInBatch("SEM ENERGIA", 0, 0, 0xFF484F58, false, poseStack.last().pose(),
                    bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            poseStack.popPose();
        } else {
            float charScaleX = cellW / 6.0F;
            float charScaleY = cellH / 9.0F;
            float scale = Math.min(charScaleX, charScaleY);

            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    char ch = be.getCharAt(c, r);
                    if (ch == ' ' || ch == '\0') continue;
                    int fg = 0xFF000000 | be.getFgAt(c, r);
                    poseStack.pushPose();
                    poseStack.translate(c * cellW + cellW * 0.1F, r * cellH + cellH * 0.1F, 0.0F);
                    poseStack.scale(scale, scale, 1.0F);
                    font.drawInBatch(String.valueOf(ch), 0, 0, fg, false, poseStack.last().pose(),
                            bufferSource, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
                    poseStack.popPose();
                }
            }
        }

        poseStack.popPose();
    }

    private static void drawQuad(VertexConsumer vc, Matrix4f mat, float x0, float y0, float x1, float y1, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        vc.addVertex(mat, x0, y1, 0.0F).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
        vc.addVertex(mat, x1, y1, 0.0F).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
        vc.addVertex(mat, x1, y0, 0.0F).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
        vc.addVertex(mat, x0, y0, 0.0F).setColor(r, g, b, a).setLight(LightTexture.FULL_BRIGHT);
    }
}
