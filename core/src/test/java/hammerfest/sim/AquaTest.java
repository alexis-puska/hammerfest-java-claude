package hammerfest.sim;

import hammerfest.net.RenderFrame;
import hammerfest.sim.entity.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Mode aquatique (variable dynamique AQUA) : porté mais posé par aucun niveau. */
class AquaTest {

    @Test
    void offByDefault() {
        Game g = ScriptEngineTest.game("");
        GameTest.run(g, 50, 0);
        assertFalse(g.fl_aqua);
        assertEquals(100, g.players().get(0).oxygen, 1e-9);
        assertTrue(Double.isNaN(g.progress), "pas de jauge");
        assertEquals(0, g.aquaTimer, 1e-9);
    }

    @Test
    void oxygenDrainsShowsTheGaugeAndDrowns() {
        Game g = ScriptEngineTest.game("");
        Player p = g.players().get(0);
        g.setDynamicVar("AQUA", "1");
        GameTest.run(g, 100, 0);
        assertTrue(g.fl_aqua);
        assertEquals(90, p.oxygen, 0.2, "-0,1 par cycle");
        assertEquals(0.9, g.progress, 0.01, "jauge à 90 %");
        assertEquals(3, g.aquaTimer, 0.1, "ondulation : +0,03 par cycle");
        RenderFrame f = RenderFrame.capture(g, java.util.List.of(), false);
        assertTrue(f.aqua);
        assertEquals(0.9f, f.progress, 0.01f);
        boolean drowned = false;
        for (int i = 0; i < 950 && !drowned; i++) {
            GameTest.run(g, 1, 0);
            drowned = p.fl_kill;
        }
        assertTrue(drowned, "noyé vers 0 (1000 cycles)");
        assertTrue(p.oxygen <= 0);
    }

    @Test
    void waveStopsOutOfWater() {
        Game g = ScriptEngineTest.game("");
        g.setDynamicVar("AQUA", "1");
        GameTest.run(g, 10, 0);
        g.setDynamicVar("AQUA", null);
        GameTest.run(g, 1, 0);
        assertEquals(0, g.aquaTimer, 1e-9);
    }
}
