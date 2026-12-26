package hammerfest.sim.entity;

import hammerfest.sim.Anim;
import hammerfest.sim.Game;

import static hammerfest.sim.Const.*;

/**
 * Portage de {@code entity/Animator.mt} : lecture des animations (image du sous-clip "sub")
 * et clignotement. Le rendu lit {@link #animId} et {@link #subFrame}.
 */
public abstract class Animator extends Trigger {

    /** Nom d'export du clip Flash de l'entité (ex. "hammer_player"). */
    public final String linkage;

    public int animId = -1;
    /** Image courante du sous-clip (1..subTotal), comme sub._currentframe. */
    public int subFrame = 1;
    public double frame;
    public double animFactor = 1.0;
    public boolean fl_anim = true;
    public boolean fl_loop;
    public boolean fl_stickyAnim;
    public boolean fl_blink = true;
    public boolean fl_alphaBlink = true;
    public double blinkTimer;
    public double blinkAlpha = 20;
    private boolean fl_blinking;
    private boolean fl_blinked = true;

    protected Animator(String linkage) {
        this.linkage = linkage;
    }

    @Override
    public void init(Game g) {
        super.init(g);
        animId = 0;
        subFrame = 1;
    }

    public void blink(double duration) {
        if (!fl_blink) return;
        fl_blinking = true;
        blinkTimer = duration;
    }

    public boolean isBlinking() {
        return fl_blinking;
    }

    /** Relance l'animation courante depuis le début (Animator.replayAnim). */
    public void replayAnim() {
        int id = animId;
        boolean loop = fl_loop;
        playAnim(new Anim(id == 1 ? 2 : 1, loop));
        playAnim(new Anim(id, loop));
    }

    public void stopBlink() {
        fl_blinking = false;
        alpha = 100;
    }

    void blinkLife() {
        if (lifeTimer / totalLife <= 0.1) blink(BLINK_DURATION_FAST);
        else if (lifeTimer / totalLife <= 0.3) blink(BLINK_DURATION);
    }

    public void onEndAnim(int id) {
        fl_stickyAnim = false;
    }

    public void playAnim(Anim a) {
        if (fl_stickyAnim || fl_kill || !fl_anim) return;
        if (animId == a.id && fl_loop == a.loop) return;
        animId = a.id;
        subFrame = 1;
        fl_loop = a.loop;
        frame = 0;
    }

    // ------------------------------------------------------------------ taille (collisions)

    /**
     * _width du clip affiché (Entity.hitBound) : cadre du dessin de l'image courante (FrameSource.clipSize), à
     * l'échelle et à la rotation de l'entité ; {@link #baseWidth()} si les images ne sont pas connues (tests).
     */
    @Override
    public double width() {
        return shownSize() ? shownW : baseWidth();
    }

    /** _height du clip affiché, voir {@link #width()}. */
    @Override
    public double height() {
        return shownSize() ? shownH : baseHeight();
    }

    /** Taille fixe à défaut des images (20 × 20). */
    protected double baseWidth() {
        return 20;
    }

    protected double baseHeight() {
        return 20;
    }

    /** _yscale de l'entité (facteur) : celui d'Entity.scale. */
    protected double shownYScale() {
        return scaleFactor;
    }

    /** Échelle verticale dessinée (RenderFrame.scales) : celle de l'entité, sauf _yscale propre (goutte de pluie). */
    public double renderYScale() {
        return scaleFactor;
    }

    /** _rotation de l'entité (degrés). */
    protected double shownRotation() {
        return rotation;
    }

    private final double[] clipSize = new double[2];
    private double shownW, shownH;
    /** Dernier état mesuré (anim, image, échelles, rotations du clip et du sous-clip) : mesure réutilisée. */
    private final double[] shownKey = new double[9];
    private boolean shownOk;

    private boolean shownSize() {
        if (game == null || game.frames == null) return false;
        double ys = shownYScale(), rot = shownRotation();
        double[] k = shownKey;
        if (k[0] == animId && k[1] == subFrame && k[2] == xscale && k[3] == ys && k[4] == rot && k[5] == subXscale
                && k[6] == subYscale && k[7] == subRotation && k[8] == 1) {
            return shownOk;
        }
        k[0] = animId; k[1] = subFrame; k[2] = xscale; k[3] = ys; k[4] = rot; k[5] = subXscale; k[6] = subYscale;
        k[7] = subRotation; k[8] = 1;
        shownOk = game.frames.clipSize(linkage, animId, subFrame, subXscale / 100, subYscale / 100, subRotation, clipSize);
        if (!shownOk) return false;
        double w = clipSize[0] * Math.abs(xscale) / 100, h = clipSize[1] * Math.abs(ys);
        if (rot != 0) { // cadre du dessin tourné
            double c = Math.abs(Math.cos(Math.toRadians(rot))), s = Math.abs(Math.sin(Math.toRadians(rot)));
            double rw = w * c + h * s, rh = w * s + h * c;
            w = rw;
            h = rh;
        }
        shownW = w;
        shownH = h;
        return true;
    }

    /** Images du sous-clip de l'animation courante. */
    public int subTotal() {
        return Math.max(1, game.frames.frames(linkage, animId));
    }

    @Override
    public void update() {
        super.update();

        if (fl_blink) {
            if (!fl_blinking && lifeTimer > 0) blinkLife();
            if (fl_blinking) {
                blinkTimer -= game.tmod;
                if (blinkTimer <= 0) {
                    if (fl_blinked) {
                        alpha = 100;
                        fl_blinked = false;
                    } else {
                        alpha = blinkAlpha;
                        fl_blinked = true;
                    }
                    blinkLife();
                }
            }
        }

        if (!fl_anim) return;

        // Lecture du sous-clip
        if (frame >= 0) {
            boolean fl_break = false;
            frame += animFactor * game.tmod;
            while (!fl_break && frame >= 1) {
                if (subFrame >= subTotal()) {
                    if (fl_loop) {
                        subFrame = 1;
                    } else {
                        frame = -1;
                        onEndAnim(animId);
                        fl_break = true;
                    }
                }
                if (!fl_break) {
                    // sub.nextFrame() : le script de l'image peut renvoyer ailleurs (gotoAndPlay de la chute d'Igor)
                    subFrame = Math.min(game.frames.enterFrame(linkage, animId, subFrame + 1), subTotal());
                    frame--;
                }
            }
        }
    }
}
