package hammerfest.sim;

import hammerfest.sim.entity.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Fin de partie faute de vies : le joueur sort de players() mais garde son score pour le récapitulatif. */
class FinalScoreTest {

    @Test
    void deadPlayerKeepsItsScore() {
        Game g = ScriptEngineTest.game("");
        Player p = g.players().get(0);
        p.score = 12_345;
        p.lives = 0;
        for (int i = 0; i < 2000 && !g.fl_gameOver; i++) {
            if (!p.fl_kill) p.forceKill(0);
            GameTest.run(g, 1, 0);
        }
        assertTrue(g.fl_gameOver);
        assertTrue(g.players().isEmpty(), "sorti du jeu");
        assertEquals(1, g.allPlayers().size());
        assertEquals(12_345, g.allPlayers().get(0).score);
    }
}
