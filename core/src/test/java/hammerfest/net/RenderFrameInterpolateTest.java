package hammerfest.net;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Image affichée entre deux cycles de la simulation (rendu à la fréquence de l'écran). */
class RenderFrameInterpolateTest {

    static RenderFrame frame(int[] ids, float[] xs, float[] ys, float scroll) {
        RenderFrame f = new RenderFrame();
        f.ids = ids;
        f.xs = xs;
        f.ys = ys;
        f.scroll = scroll;
        return f;
    }

    @Test
    void positionsBetweenTwoCycles() {
        RenderFrame a = frame(new int[]{1, 2}, new float[]{10, 100}, new float[]{20, 50}, -1);
        RenderFrame b = frame(new int[]{2, 1, 3}, new float[]{200, 14, 7}, new float[]{50, 28, 8}, -1);
        RenderFrame f = RenderFrame.interpolate(a, b, 0.25f);
        assertEquals(11, f.xs[1], 1e-4, "entité 1 au quart du chemin");
        assertEquals(22, f.ys[1], 1e-4);
        assertEquals(200, f.xs[0], 1e-4, "entité 2 téléportée (100 px) : pas d'interpolation");
        assertEquals(7, f.xs[2], 1e-4, "entité 3 apparue : à sa position");
        assertEquals(14, b.xs[1], 1e-6, "état reçu inchangé");
    }

    /** En ligne, un état sur deux : l'image sautée des animations et l'horloge des clips sont retrouvées. */
    @Test
    void animationFramesAndClockBetweenTwoSnapshots() {
        RenderFrame a = frame(new int[]{1, 2, 3}, new float[]{0, 0, 0}, new float[]{0, 0, 0}, -1);
        RenderFrame b = frame(new int[]{1, 2, 3}, new float[]{0, 0, 0}, new float[]{0, 0, 0}, -1);
        a.anims = new short[]{1, 1, 3};
        a.subs = new short[]{4, 11, 2};
        a.cycle = 100;
        b.anims = new short[]{1, 1, 5};
        b.subs = new short[]{6, 1, 1};
        b.cycle = 102;
        RenderFrame f = RenderFrame.interpolate(a, b, 0.5f);
        assertEquals(5, f.subs[0], "image sautée retrouvée (4, 5, 6)");
        assertEquals(1, f.subs[1], "boucle repartie : image reçue");
        assertEquals(1, f.subs[2], "autre animation : image reçue");
        assertEquals(101, f.cycle, "cycle intermédiaire");
        assertEquals(6, b.subs[0], "état reçu inchangé");
        assertEquals(102, b.cycle);
    }

    @Test
    void scrollAndBounds() {
        RenderFrame a = frame(new int[]{}, new float[]{}, new float[]{}, 10);
        RenderFrame b = frame(new int[]{}, new float[]{}, new float[]{}, 14);
        assertEquals(12, RenderFrame.interpolate(a, b, 0.5f).scroll, 1e-4);
        assertEquals(14, RenderFrame.interpolate(a, b, 3f).scroll, 1e-4, "au plus l'état courant");
        assertSame(b, RenderFrame.interpolate(null, b, 0.5f), "pas d'état précédent");
    }
}
