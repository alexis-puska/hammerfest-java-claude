package hammerfest.sim.entity;

import hammerfest.sim.Game;

import java.util.List;

import static hammerfest.sim.Const.*;

/**
 * Goutte de pluie du nuage de la poupée Guu (objet 100) : {@code entity/fx/Particle.mt} pour PARTICLE_RAIN, une vraie
 * entité dans le jeu d'origine. Elle tombe (gravité, sans élan), touche un joueur sans bouclier en changeant de case
 * (Physics.checkHits) : il perd 1 % de sa taille et la goutte disparaît ; au sol, elle éclate (hammer_fx_water_drop).
 * Dessinée avec les ennemis (DP_BADS) : image 9 du clip hammer_fx_particle, écrasée puis étirée en tombant.
 */
public class RainDrop extends Mover {

    /** Image du clip hammer_fx_particle : gotoAndStop(pid). */
    static final int PID = PARTICLE_RAIN;

    /** _yscale (pourcentage), distinct de l'échelle de l'entité : la goutte naît écrasée et s'étire en tombant. */
    public double yscale;
    private double skipWallsY;

    public RainDrop() {
        super("hammer_fx_particle");
        fl_anim = false;            // disableAnimator()
        fl_alphaBlink = false;
    }

    /**
     * FxManager.inGameParticles(PARTICLE_RAIN, x, y, n) : épuration à Data.MAX_FX (moitié moins de gouttes, des
     * gouttes au hasard détruites : GameMode.destroySome), puis {@code n} gouttes.
     */
    public static void spawn(Game g, double x, double y, int n) {
        List<hammerfest.sim.entity.Entity> l = new java.util.ArrayList<>();
        for (hammerfest.sim.entity.Entity e : g.getList(FX)) if (e instanceof RainDrop && !e.fl_kill) l.add(e);
        if (l.size() + n > MAX_FX) {
            n = (int) Math.ceil(n * 0.5);
            for (int k = n + l.size() - MAX_FX; k > 0 && !l.isEmpty(); k--) l.remove(g.visualRandom(l.size())).destroy();
        }
        for (int i = 0; i < n; i++) {
            RainDrop d = new RainDrop();
            d.initDrop(g, x, y);
        }
    }

    void initDrop(Game g, double x, double y) {
        init(g);
        register(FX);
        setLifeTimer(SECOND * 2 + (SECOND * 2) * g.visualRandom(100) / 100.0);
        animId = PID - 1;
        subFrame = g.visualRandom(Math.max(1, g.frames.frames(linkage, animId))) + 1;
        scale(g.visualRandom(50) + 50);
        yscale = 10;
        rotation = 5;
        alpha = g.visualRandom(70) + 30;
        moveTo(x, y);
        skipWallsY = y;
        endUpdate();
    }

    @Override
    protected double shownYScale() {
        return yscale / 100;
    }

    @Override
    public double renderYScale() {
        return yscale / 100;
    }

    /** Touche un joueur sans bouclier : il rapetisse de 1 %, la goutte disparaît. */
    @Override
    public void hit(Entity e) {
        if ((e.types & PLAYER) == 0 || ((Player) e).fl_shield) return;
        e.scale(100 * e.scaleFactor - 1);
        destroy();
    }

    @Override
    public void prefix() {
        fl_hitWall = y > skipWallsY;
        super.prefix();
    }

    @Override
    public void postfix() {
        super.postfix();
        fl_friction = false;
    }

    /** Éclate au sol : goutte d'eau à 10-59 %, retournée au hasard. */
    @Override
    public void onHitGround(double h) {
        recal();
        game.fx("hammer_fx_water_drop", x, y, 0, 100 * (game.visualRandom(2) * 2 - 1), 100, game.visualRandom(50) + 10);
        destroy();
    }

    @Override
    public void onHitCeil() {
        destroy();
    }

    @Override
    public void onHitWall() {
        if (fl_hitWall) dx = -dx * 0.5;
    }

    @Override
    public void onDeathLine() {
        destroy();
    }

    /** Particle.endUpdate : la goutte s'étire (+4 % de hauteur par cycle) et se redresse. */
    @Override
    public void endUpdate() {
        yscale = Math.min(100, yscale + (game == null ? 1 : game.tmod) * 4);
        rotation *= 0.93;
        super.endUpdate();
    }
}
