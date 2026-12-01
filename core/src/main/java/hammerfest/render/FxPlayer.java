package hammerfest.render;

import com.badlogic.gdx.graphics.g2d.SpriteBatch;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Effets visuels ponctuels (portage de {@code Animation} / {@code FxManager.attachFx}) : un clip Flash joué image par
 * image puis retiré à la fin de sa timeline.
 * <ul>
 *   <li>attachFx (cas général) : Animation.update fait {@code mc.nextFrame()} au rythme du jeu, ce qui arrête la lecture
 *   automatique du clip : une image par cycle (32 images/s). Les scripts d'image s'exécutent quand même :
 *   gotoAndPlay de fin (extendSequence, qui reste ainsi jusqu'au niveau suivant), removeMovieClip.</li>
 *   <li>clips attachés directement par depthMan.attach ({@link #SELF_PLAYING}) : ils jouent seuls à 40 images/s jusqu'à
 *   leur stop() ou removeMovieClip.</li>
 * </ul>
 */
public class FxPlayer {

    /** Nombre maximal d'effets simultanés (Data.MAX_FX). */
    static final int MAX_FX = 64;

    /** Clips attachés hors attachFx dans l'original (depthMan.attach), qui jouent seuls à 40 images/s. */
    static final java.util.Set<String> SELF_PLAYING = java.util.Set.of("hammer_fx_enter", "hammer_fx_strike",
            "hammer_fx_death", "hammer_fx_letter_pop");

    private static final class Fx {
        final String linkage;
        final float x, y, scale;
        /** Retouches du clip : _xscale / _yscale (facteurs, négatif = retourné), _rotation, _alpha. */
        float sx = 1, sy = 1, rotation, alpha = 1;
        /** Mode de fusion overlay (FxManager.attachExplosion) : approché par un éclaircissement. */
        final boolean overlay;
        final int total;
        int frame = 1;
        /** Image de départ (gotoAndStop puis lecture) et cycles écoulés depuis l'attache. */
        int start = 1, age;
        /** Clip de l'effet (boucles, arrêts, retrait), null s'il est inconnu. */
        hammerfest.data.SpriteLibrary.Clip clip;
        boolean selfPlay;

        Fx(String linkage, float x, float y, int total, float scale, boolean overlay) {
            this.overlay = overlay;
            this.linkage = linkage;
            this.x = x;
            this.y = y;
            this.total = total;
            this.scale = scale;
        }
    }

    private final Sprites sprites;
    private final List<Fx> list = new ArrayList<>();

    public FxPlayer(Sprites sprites) {
        this.sprites = sprites;
    }

    /** Ajoute un effet en coordonnées de jeu (Flash, y vers le bas). Ignoré si le clip n'existe pas. */
    public void attach(String linkage, double x, double y) {
        attach(linkage, x, y, 1);
    }

    /** Variante à l'échelle {@code scale} (_xscale = _yscale). */
    public void attach(String linkage, double x, double y, float scale) {
        attach(linkage, x, y, scale, false);
    }

    /** Variante en mode overlay (éclair lumineux). */
    public void attach(String linkage, double x, double y, float scale, boolean overlay) {
        if (!sprites.has(linkage)) return;
        if (list.size() >= MAX_FX) list.remove(0);
        add(new Fx(linkage, (float) x, (float) y, Math.max(1, sprites.frames(linkage, -1)), scale, overlay));
    }

    private void add(Fx f) {
        f.clip = sprites.symbolClip(f.linkage);
        f.selfPlay = SELF_PLAYING.contains(f.linkage);
        list.add(f);
    }

    /**
     * Effet retouché après coup (attachFx puis _rotation, _xscale, _yscale, _alpha) : échelles en facteurs
     * (négatif = retourné), rotation en degrés, alpha de 0 à 1.
     */
    public void attach(String linkage, double x, double y, float sx, float sy, float rotation, float alpha) {
        attach(linkage, x, y, sx, sy, rotation, alpha, 1);
    }

    /** Variante qui démarre à l'image {@code startFrame} (gotoAndStop puis lecture : grains de poussière). */
    public void attach(String linkage, double x, double y, float sx, float sy, float rotation, float alpha, int startFrame) {
        if (!sprites.has(linkage)) return;
        if (list.size() >= MAX_FX) list.remove(0);
        Fx f = new Fx(linkage, (float) x, (float) y, Math.max(1, sprites.frames(linkage, -1)), 1, false);
        f.sx = sx;
        f.sy = sy;
        f.rotation = rotation;
        f.alpha = alpha;
        f.frame = Math.max(1, Math.min(startFrame, f.total));
        f.start = f.frame;
        add(f);
    }

    /** Un cycle de jeu : image suivante de chaque effet, retiré à la fin de sa timeline (0). */
    public void tick() {
        for (Iterator<Fx> it = list.iterator(); it.hasNext(); ) {
            Fx f = it.next();
            f.age++;
            int frame = f.selfPlay ? selfPlayFrame(f) : nextFrame(f);
            if (frame <= 0) it.remove();
            else f.frame = frame;
        }
    }

    /**
     * Animation.update : une image par cycle (nextFrame). gotoAndPlay de l'image de saut : reprise à loopStart, sans
     * fin ; removeMovieClip par script : retrait ; sinon la dernière image reste un cycle puis l'effet est détruit.
     */
    static int nextFrame(Fx f) {
        int frame = f.start + f.age;
        hammerfest.data.SpriteLibrary.Clip c = f.clip;
        if (c == null) return frame > f.total ? 0 : frame;
        if (c.removeFrame > 0 && frame >= c.removeFrame) return 0;
        if (c.loopLength > 0 && frame > c.loopLength) {
            int from = Math.max(1, Math.min(c.loopStart, c.loopLength));
            return from + (frame - c.loopLength - 1) % (c.loopLength - from + 1);
        }
        return frame > f.total ? 0 : frame;
    }

    /**
     * Clip qui joue seul (40 images/s) : arrêté par stop(), retiré par removeMovieClip, en boucle sinon. Flèche
     * d'entrée : son script compte ses rebonds (cpt++, gotoAndPlay("loop") = image 10 tant que cpt &lt; 5 à l'image
     * 21), puis la fin et removeMovieClip à l'image 27.
     */
    static int selfPlayFrame(Fx f) {
        int n = (int) hammerfest.sim.Const.clipAge(f.age); // images jouées depuis l'attache
        hammerfest.data.SpriteLibrary.Clip c = f.clip;
        if ("hammer_fx_enter".equals(f.linkage)) {
            if (n < 20) return n + 1; // 1 à 20
            n -= 20;
            if (n < 4 * 11) return 10 + n % 11; // 4 rebonds : 10 à 20
            n -= 4 * 11;
            return n < 6 ? 21 + n : 0; // 21 à 26, retrait à 27
        }
        int frame = n + 1;
        if (c == null) return frame > f.total ? 0 : frame;
        if (c.removeFrame > 0 && frame >= c.removeFrame) return 0;
        return hammerfest.render.Sprites.clipFrame(c, n);
    }

    public void clear() {
        list.clear();
    }

    public void render(SpriteBatch batch, float xOffset, float worldHeight) {
        long clock = sprites.animClock;
        for (Fx f : list) {
            sprites.animClock = f.age; // couches de l'effet (éléments qui jouent seuls) : depuis son apparition
            if (f.overlay) batch.setBlendFunction(com.badlogic.gdx.graphics.GL20.GL_DST_COLOR, com.badlogic.gdx.graphics.GL20.GL_ONE);
            if (f.alpha < 1) batch.setColor(1, 1, 1, f.alpha);
            sprites.draw(batch, f.linkage, -1, f.frame, xOffset + f.x, f.y, f.scale * f.sx, f.scale * f.sy, f.rotation, worldHeight);
            if (f.alpha < 1) batch.setColor(1, 1, 1, 1);
            if (f.overlay) batch.setBlendFunction(com.badlogic.gdx.graphics.GL20.GL_SRC_ALPHA, com.badlogic.gdx.graphics.GL20.GL_ONE_MINUS_SRC_ALPHA);
        }
        sprites.animClock = clock;
    }
}
