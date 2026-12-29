package end2120.gwopvp.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import end2120.gwopvp.ArenaData;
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

/**
 * Spawn / objective markers while a marker item is held, and during Search and Destroy:
 * a light beam on each objective (letters and distances are HUD waypoints).
 */
public final class WorldRender {
    private WorldRender() {}

    private static final double FRAME_H = 2.5;

    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Projection.capture(e);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        MarkerItem.Kind held = heldKind(mc.player.getMainHandItem());
        if (held == null) held = heldKind(mc.player.getOffhandItem());
        boolean snd = ClientState.pvpOn() && ClientState.active && ClientState.mode == Mode.SEARCH_AND_DESTROY
                && ClientState.phase >= ClientState.PHASE_PREPARE;
        if (held == null && !snd) return;

        PoseStack ps = e.getPoseStack();
        Camera cam = e.getCamera();
        Vec3 c = cam.getPosition();
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        var dim = mc.level.dimension();

        if (held == MarkerItem.Kind.SPAWN) {
            VertexConsumer lines = buf.getBuffer(RenderType.lines());
            ps.pushPose();
            ps.translate(-c.x, -c.y, -c.z);
            for (ArenaData.Marker m : ClientState.spawns.values()) {
                if (!m.dim().equals(dim)) continue;
                LevelRenderer.renderLineBox(ps, lines, new AABB(m.pos()).deflate(0.05), 0.3f, 0.9f, 1f, 1f);
                Vec3 base = Vec3.atBottomCenterOf(m.pos()).add(0, 0.05, 0);
                double dx = -Math.sin(Math.toRadians(m.yaw())) * 0.9, dz = Math.cos(Math.toRadians(m.yaw())) * 0.9;
                LevelRenderer.renderLineBox(ps, lines, new AABB(base.x + dx - 0.08, base.y, base.z + dz - 0.08,
                        base.x + dx + 0.08, base.y + 0.16, base.z + dz + 0.08), 0.3f, 0.9f, 1f, 1f);
            }
            ps.popPose();
            buf.endBatch(RenderType.lines());
            for (Map.Entry<Character, ArenaData.Marker> en : ClientState.spawns.entrySet()) {
                ArenaData.Marker m = en.getValue();
                if (!m.dim().equals(dim)) continue;
                label(ps, cam, buf, mc.font, Vec3.atBottomCenterOf(m.pos()).add(0, 1.6, 0), "SPAWN " + en.getKey(), 0x4FE3F0, 1f);
            }
        }

        if (held == MarkerItem.Kind.LOBBY_SPAWN || held == MarkerItem.Kind.ARENA_RESPAWN) {
            char key = held == MarkerItem.Kind.LOBBY_SPAWN ? ArenaData.LOBBY_SPAWN : ArenaData.ARENA_RESPAWN;
            ArenaData.Marker m = ClientState.points.get(key);
            if (m != null && m.dim().equals(dim)) {
                float r = key == ArenaData.LOBBY_SPAWN ? 0.35f : 1f, g = key == ArenaData.LOBBY_SPAWN ? 1f : 0.4f, b = 0.35f;
                VertexConsumer lines = buf.getBuffer(RenderType.lines());
                ps.pushPose();
                ps.translate(-c.x, -c.y, -c.z);
                LevelRenderer.renderLineBox(ps, lines, new AABB(m.pos()).deflate(0.05), r, g, b, 1f);
                Vec3 base = Vec3.atBottomCenterOf(m.pos()).add(0, 0.05, 0);
                double dx = -Math.sin(Math.toRadians(m.yaw())) * 0.9, dz = Math.cos(Math.toRadians(m.yaw())) * 0.9;
                LevelRenderer.renderLineBox(ps, lines, new AABB(base.x + dx - 0.08, base.y, base.z + dz - 0.08,
                        base.x + dx + 0.08, base.y + 0.16, base.z + dz + 0.08), r, g, b, 1f);
                ps.popPose();
                buf.endBatch(RenderType.lines());
                label(ps, cam, buf, mc.font, Vec3.atBottomCenterOf(m.pos()).add(0, 1.6, 0),
                        key == ArenaData.LOBBY_SPAWN ? "LOBBY" : "ARENA RESPAWN", key == ArenaData.LOBBY_SPAWN ? 0x5AFF5A : 0xFF6666, 1f);
            }
        }

        if (held == MarkerItem.Kind.BOMB_START) {
            ArenaData.Marker m = ClientState.points.get(ArenaData.BOMB_START), a = ClientState.spawns.get('A');
            VertexConsumer lines = buf.getBuffer(RenderType.lines());
            ps.pushPose();
            ps.translate(-c.x, -c.y, -c.z);
            // the attackers' spawn as a reference
            if (a != null && a.dim().equals(dim)) LevelRenderer.renderLineBox(ps, lines, new AABB(a.pos()).deflate(0.05), 0.3f, 0.9f, 1f, 1f);
            if (m != null && m.dim().equals(dim)) {
                LevelRenderer.renderLineBox(ps, lines, new AABB(m.pos()).deflate(0.05), 1f, 0.85f, 0.25f, 1f);
                Vec3 b = Vec3.atBottomCenterOf(m.pos());
                LevelRenderer.renderLineBox(ps, lines, new AABB(b.x - 0.25, b.y, b.z - 0.18, b.x + 0.25, b.y + 0.3, b.z + 0.18), 1f, 0.85f, 0.25f, 1f);
            }
            ps.popPose();
            buf.endBatch(RenderType.lines());
            if (a != null && a.dim().equals(dim)) label(ps, cam, buf, mc.font, Vec3.atBottomCenterOf(a.pos()).add(0, 1.6, 0), "SPAWN A", 0x4FE3F0, 0.7f);
            if (m != null && m.dim().equals(dim)) label(ps, cam, buf, mc.font, Vec3.atBottomCenterOf(m.pos()).add(0, 0.8, 0), "BOMB", 0xFFD84A, 1.3f);
        }

        if (held == MarkerItem.Kind.ARENA_AREA) arenaArea(ps, cam, buf, mc, dim);

        if (held == MarkerItem.Kind.OBJECTIVE || snd) {
            for (Map.Entry<Character, ArenaData.Marker> en : ClientState.objectives.entrySet()) {
                ArenaData.Marker m = en.getValue();
                if (!m.dim().equals(dim)) continue;
                boolean bombDown = snd && ClientState.bomb == ClientState.BOMB_PLANTED;
                boolean planted = bombDown && ClientState.site == en.getKey();
                if (bombDown && !planted) continue; // after the plant only the armed objective is shown
                int rgb = planted ? 0xFF4A4A : (!snd || ClientState.amAttacker() ? 0xFFC83C : 0x4FE3F0);
                objective(ps, cam, buf, mc, m, en.getKey(), rgb, planted);
            }

        }
        buf.endBatch();
    }

    private static MarkerItem.Kind heldKind(ItemStack s) {
        return s.getItem() instanceof MarkerItem m ? m.kind : null;
    }

    /** The two corners and the arena rectangle (XZ, any height): drawn from the lower corner up 4 blocks. */
    private static void arenaArea(PoseStack ps, Camera cam, MultiBufferSource.BufferSource buf, Minecraft mc,
                                  net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {
        Vec3 c = cam.getPosition();
        ArenaData.Marker a = ClientState.arena.get('1'), b = ClientState.arena.get('2');
        VertexConsumer lines = buf.getBuffer(RenderType.lines());
        ps.pushPose();
        ps.translate(-c.x, -c.y, -c.z);
        for (ArenaData.Marker m : new ArenaData.Marker[]{a, b}) {
            if (m != null && m.dim().equals(dim)) LevelRenderer.renderLineBox(ps, lines, new AABB(m.pos()).deflate(0.05), 1f, 0.55f, 0.2f, 1f);
        }
        boolean full = a != null && b != null && a.dim().equals(dim) && b.dim().equals(dim);
        if (full) {
            double minX = Math.min(a.pos().getX(), b.pos().getX()), maxX = Math.max(a.pos().getX(), b.pos().getX()) + 1;
            double minZ = Math.min(a.pos().getZ(), b.pos().getZ()), maxZ = Math.max(a.pos().getZ(), b.pos().getZ()) + 1;
            double y = Math.min(a.pos().getY(), b.pos().getY());
            LevelRenderer.renderLineBox(ps, lines, minX, y, minZ, maxX, y + 4, maxZ, 1f, 0.45f, 0.15f, 1f);
        }
        ps.popPose();
        buf.endBatch(RenderType.lines());
        for (var en : ClientState.arena.entrySet()) {
            if (!en.getValue().dim().equals(dim)) continue;
            label(ps, cam, buf, mc.font, Vec3.atBottomCenterOf(en.getValue().pos()).add(0, 1.6, 0), "ARENA " + en.getKey(), 0xFF8C3C, 1f);
        }
    }

    /** Beam, plant zone frame (with a faint floor) and the letter + distance label. */
    private static void objective(PoseStack ps, Camera cam, MultiBufferSource.BufferSource buf, Minecraft mc,
                                  ArenaData.Marker m, char letter, int rgb, boolean planted) {
        Vec3 c = cam.getPosition();
        double cx = m.pos().getX() + 0.5, cz = m.pos().getZ() + 0.5, y = m.pos().getY();
        float r = ((rgb >> 16) & 0xFF) / 255f, g = ((rgb >> 8) & 0xFF) / 255f, b = (rgb & 0xFF) / 255f;
        double pulse = planted ? 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 120.0) : 1.0;

        ps.pushPose();
        ps.translate(-c.x, -c.y, -c.z);
        Matrix4f mat = ps.last().pose();

        // light beam on the objective
        VertexConsumer quads = buf.getBuffer(RenderType.debugQuads());
        float a = (float) (0.30 * pulse);
        double w = 0.18, top = y + 80;
        quad(quads, mat, cx - w, y, cz, cx + w, y, cz, cx + w, top, cz, cx - w, top, cz, r, g, b, a);
        quad(quads, mat, cx, y, cz - w, cx, y, cz + w, cx, top, cz + w, cx, top, cz - w, r, g, b, a);
        buf.endBatch(RenderType.debugQuads());

        ps.popPose();

        // in a match the letter + distance are HUD waypoints; while setting up, label it in the world
        if (!(ClientState.active && ClientState.mode == Mode.SEARCH_AND_DESTROY)) {
            Vec3 at = new Vec3(cx, y + FRAME_H + 0.8, cz);
            int dist = (int) Math.round(mc.player.position().distanceTo(new Vec3(cx, y, cz)));
            label(ps, cam, buf, mc.font, at, String.valueOf(letter), rgb, 2.6f);
            label(ps, cam, buf, mc.font, at.add(0, -0.01, 0), "", rgb, 1f, dist + "m");
        }
    }

    private static void quad(VertexConsumer v, Matrix4f m, double x1, double y1, double z1, double x2, double y2, double z2,
                             double x3, double y3, double z3, double x4, double y4, double z4, float r, float g, float b, float a) {
        // both windings so the face shows from either side
        v.addVertex(m, (float) x1, (float) y1, (float) z1).setColor(r, g, b, a);
        v.addVertex(m, (float) x2, (float) y2, (float) z2).setColor(r, g, b, a);
        v.addVertex(m, (float) x3, (float) y3, (float) z3).setColor(r, g, b, a);
        v.addVertex(m, (float) x4, (float) y4, (float) z4).setColor(r, g, b, a);
        v.addVertex(m, (float) x4, (float) y4, (float) z4).setColor(r, g, b, a);
        v.addVertex(m, (float) x3, (float) y3, (float) z3).setColor(r, g, b, a);
        v.addVertex(m, (float) x2, (float) y2, (float) z2).setColor(r, g, b, a);
        v.addVertex(m, (float) x1, (float) y1, (float) z1).setColor(r, g, b, a);
    }

    private static void label(PoseStack ps, Camera cam, MultiBufferSource buf, Font font, Vec3 at, String text, int rgb, float size) {
        label(ps, cam, buf, font, at, text, rgb, size, null);
    }

    /** Billboard text visible through walls; grows with distance so it stays readable, shrinks right in front of the eyes. Optional small line below. */
    private static void label(PoseStack ps, Camera cam, MultiBufferSource buf, Font font, Vec3 at, String text, int rgb, float size,
                              String below) {
        Vec3 c = cam.getPosition();
        double dist = at.distanceTo(c);
        float scale = 0.03f * (float) (dist < 4.5 ? Math.max(0.12, dist / 4.5) : Math.max(1.0, dist / 8.0));
        ps.pushPose();
        ps.translate(at.x - c.x, at.y - c.y, at.z - c.z);
        ps.mulPose(cam.rotation());
        ps.scale(scale, -scale, scale);
        if (!text.isEmpty()) {
            ps.pushPose();
            ps.scale(size, size, size);
            Matrix4f m = ps.last().pose();
            font.drawInBatch(text, -font.width(text) / 2f, -4, 0xFF000000 | rgb, false, m, buf, Font.DisplayMode.SEE_THROUGH,
                    0x70000000, 0xF000F0);
            ps.popPose();
        }
        if (below != null) {
            Matrix4f m = ps.last().pose();
            font.drawInBatch(below, -font.width(below) / 2f, 16, 0xFFFFFFFF, false, m, buf, Font.DisplayMode.SEE_THROUGH,
                    0x70000000, 0xF000F0);
        }
        ps.popPose();
    }
}
