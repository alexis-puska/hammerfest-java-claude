package hammerfest.sim;

import hammerfest.sim.entity.Player;
import hammerfest.sim.entity.RainDrop;
import hammerfest.sim.entity.SpecialItem;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Poupée Guu (objet 100) : la pluie du nuage rapetisse le joueur qui reste dessous (1 % par goutte reçue), jusqu'à la
 * mort à 60 % ; le bouclier la rend inoffensive.
 */
class GuuRainTest {

    private static Player guu(Game g) {
        GameTest.run(g, 5, 0);
        Player p = g.players().get(0);
        SpecialItem.attach(g, p.x, p.y, 100, 0).execute(p);
        return p;
    }

    private static int drops(Game g) {
        int n = 0;
        for (hammerfest.sim.entity.Entity e : g.getList(Const.FX)) if (e instanceof RainDrop && !e.fl_kill) n++;
        return n;
    }

    @Test
    void rainShrinksThePlayerUntilDeath() {
        Game g = ScriptEngineTest.game("");
        Player p = guu(g);
        GameTest.run(g, 20, 0);
        assertTrue(drops(g) > 0, "il pleut");
        assertTrue(drops(g) <= Const.MAX_FX, "au plus Data.MAX_FX gouttes");
        assertTrue(p.scaleFactor < 0.95, "rapetissé : " + p.scaleFactor);
        for (int i = 0; i < 400 && !p.fl_kill; i++) GameTest.run(g, 1, 0);
        assertTrue(p.fl_kill, "mort sous la pluie");
        assertFalse(p.specialMan.active(100), "plus de nuage");
    }

    @Test
    void shieldKeepsTheSize() {
        Game g = ScriptEngineTest.game("");
        Player p = guu(g);
        p.shield(Const.SECOND * 100);
        GameTest.run(g, 60, 0);
        assertTrue(drops(g) > 0, "il pleut");
        assertEquals(1.0, p.scaleFactor, 1e-9);
    }
}
