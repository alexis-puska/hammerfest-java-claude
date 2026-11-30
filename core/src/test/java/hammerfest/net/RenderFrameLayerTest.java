package hammerfest.net;

import hammerfest.data.LevelData;
import hammerfest.data.LevelSet;
import hammerfest.sim.Const;
import hammerfest.sim.FrameSource;
import hammerfest.sim.Game;
import hammerfest.sim.InputFrame;
import hammerfest.sim.entity.Bad;
import hammerfest.sim.entity.Entity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Glaçon d'un ennemi gelé : dessiné sous les bombes (DP_BADS sous DP_BOMBS), attaché à son ennemi en ligne. */
class RenderFrameLayerTest {

    @Test
    void iceIsDrawnBelowBombs() {
        LevelData l = new LevelData();
        int[][] grid = new int[LevelData.WIDTH][LevelData.HEIGHT];
        for (int x = 0; x < LevelData.WIDTH; x++) grid[x][15] = 1;
        l.setGrid(grid);
        l.playerX = 5;
        l.playerY = 14;
        l.badList.add(new LevelData.Bad(Const.BAD_CERISE, 15, 14));
        LevelSet set = new LevelSet("test");
        set.levels.add(l);
        Game g = new Game(set, FrameSource.DEFAULT, 3L, Set.of(), Set.of());
        g.start(0, 1);
        for (int i = 0; i < 32; i++) g.tick(new InputFrame(g.cycle, 0));
        ((Bad) g.getList(Const.BAD).get(0)).freeze(Const.FREEZE_DURATION);
        g.tick(new InputFrame(g.cycle, InputFrame.BOMB));
        List<Entity> bombs = g.getList(Const.BOMB);
        assertEquals(1, bombs.size());

        RenderFrame f = RenderFrame.capture(g, List.of(), false);
        assertEquals(4, f.ice.length, "un glaçon");
        int bomb = -1;
        for (int i = 0; i < f.ids.length; i++) if (f.ids[i] == bombs.get(0).uniqId) bomb = i;
        assertEquals(bomb, f.bombEntities, "glaçon dessiné juste avant la bombe");
        assertTrue(f.bombEntities > f.playerEntities, "après le joueur et l'ennemi");

        // en ligne : le glaçon porte l'identifiant de son ennemi et suit sa position interpolée
        Bad bad = (Bad) g.getList(Const.BAD).get(0);
        assertArrayEquals(new int[]{bad.uniqId}, f.iceIds);
        int i = -1;
        for (int k = 0; k < f.ids.length; k++) if (f.ids[k] == bad.uniqId) i = k;
        RenderFrame shown = new RenderFrame();
        shown.xs = f.xs.clone();
        shown.ys = f.ys.clone();
        shown.xs[i] += 3;
        shown.ys[i] -= 2;
        float[] ice = RenderFrame.follow(f, shown, f.ice, f.iceIds, 4);
        assertEquals(f.ice[0] + 3, ice[0], 1e-4);
        assertEquals(f.ice[1] - 2, ice[1], 1e-4);
        assertEquals(f.ice[2], ice[2], 1e-6, "échelles inchangées");
        assertEquals(f.ice[3], ice[3], 1e-6);
    }
}
