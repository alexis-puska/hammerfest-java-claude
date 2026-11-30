package hammerfest.sim.entity.bad;

import hammerfest.data.LevelData;
import hammerfest.data.LevelSet;
import hammerfest.net.RenderFrame;
import hammerfest.sim.Const;
import hammerfest.sim.FrameSource;
import hammerfest.sim.Game;
import hammerfest.sim.InputFrame;
import hammerfest.sim.entity.Entity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Piques : simulation à y - 1 comme l'original (Trigger.moveTo), dessinées posées sur leur dalle. */
class SpearTest {

    @Test
    void drawnOnTheirTile() {
        LevelData l = new LevelData();
        int[][] grid = new int[LevelData.WIDTH][LevelData.HEIGHT];
        for (int x = 0; x < LevelData.WIDTH; x++) grid[x][15] = 1;
        grid[10][5] = 1;
        l.setGrid(grid);
        l.playerX = 2;
        l.playerY = 14;
        l.badList.add(new LevelData.Bad(Const.BAD_CERISE, 15, 14));
        l.badList.add(new LevelData.Bad(Const.BAD_SPEAR, 8, 14)); // sur le sol (ligne 15)
        l.badList.add(new LevelData.Bad(Const.BAD_SPEAR, 10, 6)); // sous le bloc (10, 5)
        LevelSet set = new LevelSet("test");
        set.levels.add(l);
        Game g = new Game(set, FrameSource.DEFAULT, 3L, Set.of(), Set.of());
        g.start(0, 1);
        g.tick(new InputFrame(g.cycle, 0));

        List<Entity> spears = g.getList(Const.SPEAR);
        assertEquals(2, spears.size());
        assertEquals(15 * Const.CASE_HEIGHT - 1, spears.get(0).y, 1e-9, "simulation : y - 1 comme l'original");

        RenderFrame f = RenderFrame.capture(g, List.of(), false);
        int found = 0;
        for (int i = 0; i < f.ids.length; i++) {
            if (!f.links[i].equals("hammer_bad_spear")) continue;
            found++;
            if (f.anims[i] == 0) assertEquals(15 * Const.CASE_HEIGHT, f.ys[i], 1e-4, "pique du sol : base sur la dalle");
            else assertEquals(7 * Const.CASE_HEIGHT, f.ys[i], 1e-4, "pique du plafond : bas de sa case");
        }
        assertEquals(2, found);
    }
}
