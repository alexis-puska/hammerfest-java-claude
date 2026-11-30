package hammerfest.sim;

import hammerfest.sim.entity.Entity;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Taille de collision des entités : dessin affiché (FrameSource.clipSize) à l'échelle et à la rotation de l'entité. */
class HitSizeTest {

    /** Images factices : tout clip mesure 40 × 30 px. */
    static final FrameSource FORTY_BY_THIRTY = new FrameSource() {
        @Override
        public int frames(String linkage, int animId) {
            return 10;
        }

        @Override
        public boolean clipSize(String linkage, int animId, int subFrame, double subSx, double subSy, double subRot,
                                double[] out) {
            out[0] = 40 * subSx;
            out[1] = 30 * subSy;
            return true;
        }
    };

    static Game game(FrameSource fs) throws Exception {
        Game g = new Game(DimensionTest.load("adventure"), fs, 3L, Set.of(), Set.of());
        g.start(2, 1);
        return g;
    }

    @Test
    void entitiesUseTheShownDrawingScaled() throws Exception {
        Game g = game(FORTY_BY_THIRTY);
        Entity bad = g.getList(Const.BAD).get(0);
        bad.scale(90);
        assertEquals(36, bad.width(), 0.01, "_width = 40 × 90 %");
        assertEquals(27, bad.height(), 0.01, "_height = 30 × 90 %");
        bad.rotation = 90;
        assertEquals(27, bad.width(), 0.01, "tourné d'un quart : largeur et hauteur échangées");
        assertEquals(36, bad.height(), 0.01);
        bad.rotation = 0;
        bad.subXscale = 200; // déformation du sous-clip (blob qui tire)
        assertEquals(72, bad.width(), 0.01);
        Entity player = g.players().get(0);
        assertEquals(40, player.width(), 0.01);
        assertEquals(30, player.height(), 0.01);
    }

    @Test
    void withoutImagesTheOldFixedBoxesRemain() throws Exception {
        Game g = game(FrameSource.DEFAULT);
        assertEquals(22, g.players().get(0).width(), 0.01);
        assertEquals(34, g.players().get(0).height(), 0.01);
    }
}
