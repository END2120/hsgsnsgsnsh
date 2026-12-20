package end2120.gwopvp.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

/** World -> GUI coordinates, using the camera of the last rendered frame (for HUD waypoints). */
public final class Projection {
    private Projection() {}

    private static final Matrix4f proj = new Matrix4f();
    private static final Matrix4f view = new Matrix4f();
    private static Vec3 cam = Vec3.ZERO;
    private static boolean valid;

    public static void capture(RenderLevelStageEvent e) {
        Camera c = e.getCamera();
        cam = c.getPosition();
        proj.set(e.getProjectionMatrix());
        view.identity().rotation(new Quaternionf(c.rotation()).conjugate());
        valid = true;
    }

    /**
     * @return {x, y, onScreen(1/0), behind(1/0)} in GUI pixels; off-screen points are clamped to the screen edge.
     */
    public static float[] toScreen(Vec3 p, int guiW, int guiH, float margin) {
        if (!valid) return null;
        Vector4f v = new Vector4f((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z), 1f);
        v.mul(view);
        v.mul(proj);
        boolean behind = v.w <= 0.0001f;
        float nx = v.x / Math.abs(v.w), ny = v.y / Math.abs(v.w);
        if (behind) {
            nx = -nx;
            ny = -ny;
        }
        float sx = (nx * 0.5f + 0.5f) * guiW, sy = (1f - (ny * 0.5f + 0.5f)) * guiH;
        boolean on = !behind && sx >= margin && sx <= guiW - margin && sy >= margin && sy <= guiH - margin;
        if (!on) {
            // push to the edge along the direction from the centre
            float cx = guiW / 2f, cy = guiH / 2f;
            float dx = sx - cx, dy = sy - cy;
            if (behind && Math.abs(dx) < 1 && Math.abs(dy) < 1) dy = 1;
            float kx = dx == 0 ? Float.MAX_VALUE : (cx - margin) / Math.abs(dx);
            float ky = dy == 0 ? Float.MAX_VALUE : (cy - margin) / Math.abs(dy);
            float k = Math.min(kx, ky);
            sx = cx + dx * k;
            sy = cy + dy * k;
        }
        return new float[]{sx, sy, on ? 1 : 0, behind ? 1 : 0};
    }

    public static double distance(Vec3 p) {
        var pl = Minecraft.getInstance().player;
        return pl == null ? 0 : pl.position().distanceTo(p);
    }
}
