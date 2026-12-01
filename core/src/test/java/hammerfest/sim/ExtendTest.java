package hammerfest.sim;

import hammerfest.sim.entity.Player;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Mot CRISTAL (lettres EXTEND) : la 7e lettre donne une vie, vide le mot ; dans l'ordre, bonus PARFAIT. */
class ExtendTest {

    @Test
    void sevenLettersGiveALifeAndClearTheWord() throws Exception {
        Game g = new Game(DimensionTest.load("adventure"), FrameSource.DEFAULT, 3L, Set.of(), Set.of());
        g.start(2, 1);
        Player p = g.players().get(0);
        p.score = 200000; // au-delà du palier de 100 000 : seule la vie du mot compte (bonus 150 000 en dessous de 500 000)
        int lives = p.lives, score = p.score;
        for (int i = 0; i < 6; i++) g.debugAddLetter(true);
        assertEquals(0b0111111, p.extendMask(), "6 lettres allumées");
        assertEquals(lives, p.lives);
        g.drainEvents();
        g.debugAddLetter(true);
        assertEquals(0, p.extendMask(), "mot complet : bandeau vidé");
        assertEquals(lives + 1, p.lives, "une vie en plus");
        assertEquals(score + 150000, p.score, "lettres dans l'ordre : bonus PARFAIT");
        assertTrue(g.drainEvents().stream().anyMatch(e -> e.name.startsWith("letterPop:0|6")), "effet de la lettre");
        GameTest.run(g, 1, 0); // détruits par executeExtend, retirés au nettoyage du cycle (cleanKills)
        assertTrue(g.getList(Const.BAD).isEmpty(), "ennemis détruits (executeExtend)");
    }

    @Test
    void lettersInRandomOrderGiveNoPerfectBonus() throws Exception {
        Game g = new Game(DimensionTest.load("adventure"), FrameSource.DEFAULT, 3L, Set.of(), Set.of());
        g.start(2, 1);
        Player p = g.players().get(0);
        p.score = 200000;
        int lives = p.lives;
        for (int i = 0; i < 7; i++) {
            g.debugAddLetter(false);
            GameTest.run(g, 1, 0);
        }
        assertEquals(0, p.extendMask(), "mot complet : bandeau vidé");
        assertEquals(lives + 1, p.lives, "une vie en plus");
        assertTrue(p.score < 350000, "lettres dans le désordre : pas de bonus PARFAIT (" + p.score + ")");
    }
}
