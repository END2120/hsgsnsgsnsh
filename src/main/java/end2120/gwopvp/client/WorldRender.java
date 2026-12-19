package end2120.gwopvp.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import end2120.gwopvp.ArenaData;
import end2120.gwopvp.GwoPvp;
import end2120.gwopvp.Mode;
import end2120.gwopvp.item.MarkerItem;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Draws spawn / objective markers while a marker item is held, and S&D objective labels during a match. */
public final class WorldRender {
    private WorldRender() {}

    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        MarkerItem.Kind held = heldKind(mc.player.getMainHandItem());
        if (held == null) held = heldKind(mc.player.getOffhandItem());
        boolean snd = ClientState.active && ClientState.mode == Mode.SEARCH_AND_DESTROY && ClientState.phase >= ClientState.PHASE_PREPARE;
        if (held == null && !snd) return;

        PoseStack ps = e.getPoseStack();
        Camera cam = e.getCamera();
        Vec3 c = cam.getPosition();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        var dim = mc.level.dimension();

        if (held != null) {
            Map<Character, ArenaData.Marker> map = held == MarkerItem.Kind.SPAWN ? ClientState.spawns : ClientState.objectives;
            float r = held == MarkerItem.Kind.SPAWN ? 0.3f : 1f, g = held == MarkerItem.Kind.SPAWN ? 0.9f : 0.75f,
                    b = held == MarkerItem.Kind.SPAWN ? 1f : 0.2f;
            VertexConsumer lines = buf.getBuffer(RenderType.lines());
            ps.pushPose();
            ps.translate(-c.x, -c.y, -c.z);
            for (ArenaData.Marker m : map.values()) {
                if (!m.dim().equals(dim)) continue;
                LevelRenderer.renderLineBox(ps, lines, new AABB(m.pos()).deflate(0.05), r, g, b, 1f);
                if (held == MarkerItem.Kind.SPAWN) {
                    // facing direction
                    Vec3 base = Vec3.atBottomCenterOf(m.pos()).add(0, 0.05, 0);
                    double dx = -Math.sin(Math.toRadians(m.yaw())) * 0.9, dz = Math.cos(Math.toRadians(m.yaw())) * 0.9;
                    LevelRenderer.renderLineBox(ps, lines, new AABB(base.x + dx - 0.08, base.y, base.z + dz - 0.08,
                            base.x + dx + 0.08, base.y + 0.16, base.z + dz + 0.08), r, g, b, 1f);
                }
            }
            ps.popPose();
            buf.endBatch(RenderType.lines());
            int color = held == MarkerItem.Kind.SPAWN ? 0x4FE3F0 : 0xFFC040;
            String prefix = held == MarkerItem.Kind.SPAWN ? "SPAWN " : "OBJ ";
            for (Map.Entry<Character, ArenaData.Marker> en : map.entrySet()) {
                ArenaData.Marker m = en.getValue();
                if (!m.dim().equals(dim)) continue;
                label(ps, cam, buf, mc.font, Vec3.atBottomCenterOf(m.pos()).add(0, 1.6, 0), prefix + en.getKey(), color);
            }
        }
        if (snd) {
            for (Map.Entry<Character, ArenaData.Marker> en : ClientState.objectives.entrySet()) {
                ArenaData.Marker m = en.getValue();
                if (!m.dim().equals(dim)) continue;
                boolean planted = ClientState.bomb == ClientState.BOMB_PLANTED && ClientState.site == en.getKey();
                int color = planted ? 0xFF4A4A : (ClientState.amAttacker() ? 0xFFD84A : 0x4FE3F0);
                label(ps, cam, buf, mc.font, Vec3.atBottomCenterOf(m.pos()).add(0, 2.2, 0), String.valueOf(en.getKey()), color);
            }
            if (ClientState.bomb == ClientState.BOMB_PLANTED && ClientState.bombPos != null) {
                label(ps, cam, buf, mc.font, ClientState.bombPos.add(0, 0.9, 0), "BOMB", 0xFF4A4A);
            }
        }
        buf.endBatch();
    }

    private static MarkerItem.Kind heldKind(ItemStack s) {
        if (s.is(GwoPvp.SPAWN_MARKER.get())) return MarkerItem.Kind.SPAWN;
        if (s.is(GwoPvp.OBJECTIVE_MARKER.get())) return MarkerItem.Kind.OBJECTIVE;
        return null;
    }

    /** Billboard text visible through walls; grows with distance so it stays readable. */
    private static void label(PoseStack ps, Camera cam, MultiBufferSource buf, Font font, Vec3 at, String text, int rgb) {
        Vec3 c = cam.getPosition();
        double dist = at.distanceTo(c);
        float scale = 0.03f * (float) Math.max(1.0, dist / 8.0);
        ps.pushPose();
        ps.translate(at.x - c.x, at.y - c.y, at.z - c.z);
        ps.mulPose(cam.rotation());
        ps.scale(scale, -scale, scale);
        Matrix4f m = ps.last().pose();
        float x = -font.width(text) / 2f;
        font.drawInBatch(text, x, 0, 0xFF000000 | rgb, false, m, buf, Font.DisplayMode.SEE_THROUGH, 0x60000000, 0xF000F0);
        ps.popPose();
    }
}
