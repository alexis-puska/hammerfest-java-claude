package hammerfest.intro;

import hammerfest.json.Jsons;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Intro rejouée sans affichage (assets/intro, écrits par tools:packIntro) : chaque scène va jusqu'au bout. */
class IntroPlayerTest {

    static IntroMovie movie(String name) throws Exception {
        return Jsons.read(Files.readString(Path.of("intro/" + name + ".json"), StandardCharsets.UTF_8), IntroMovie.class);
    }

    @Test
    void tuberculozSceneReachesTheDesert() throws Exception {
        IntroPlayer p = new IntroPlayer(movie("intro"), "intro");
        IntroPlayer.Clip main = p.root.clip("main");
        assertNotNull(main);
        double lastStep = Double.NaN;
        StringBuilder steps = new StringBuilder();
        int n = 0;
        while (p.root.frame == 1 && n < 20_000) {
            p.tick();
            n++;
            double s = main.num("step");
            if (s != lastStep && !(Double.isNaN(s) && Double.isNaN(lastStep))) {
                steps.append(String.format("%d:%s ", n, s));
                lastStep = s;
            }
        }
        System.out.println("scène de Tuberculoz : " + n + " cycles (" + n / 40 + " s), étapes " + steps);
        assertEquals(2, p.root.frame, "la scène finit par _root.gotoAndStop(2) ; étapes : " + steps);
    }

    @Test
    void desertShowsTheTextsThenEnds() throws Exception {
        IntroPlayer p = new IntroPlayer(movie("introDesert"), "introDesert");
        IntroPlayer.Clip main2 = p.root.clip("main2");
        assertNotNull(main2);
        int n = 0, texts = 0;
        Object last = null;
        while (!p.finished && n < 20_000) {
            p.tick();
            n++;
            IntroPlayer.Clip box = main2.clip("textBox");
            IntroPlayer.Clip sub = box == null ? null : box.clip("sub");
            Object txt = sub == null ? null : sub.vars.get("txt");
            if (txt != null && txt != last) {
                texts++;
                last = txt;
            }
        }
        System.out.println("désert : " + n + " cycles (" + n / 40 + " s), " + texts + " textes");
        assertTrue(p.finished, "fin du désert (getURL)");
        assertTrue(texts >= 6, "textes affichés : " + texts); // le dernier (vide) tombe pendant le fondu
        assertEquals(100, main2.num(IntroScripts.FADE), 1e-9, "fondu au noir terminé");
    }

    @Test
    void clickOnTheStageSkipsTheIntro() throws Exception {
        IntroPlayer p = new IntroPlayer(movie("intro"), "intro");
        p.tick();
        p.click(200, 150);
        assertTrue(p.finished);
    }
}
