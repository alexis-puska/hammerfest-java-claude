package hammerfest.sim;

import java.util.Random;

/**
 * Hasard de la simulation : même suite de tirages que {@link Random} pour une même graine, mais dont l'état peut être
 * relu puis remis (niveau relancé avec la touche 7 : ennemis et objets tirés comme la première fois).
 */
class SimRandom extends Random {

    private static final long MULTIPLIER = 0x5DEECE66DL, MASK = (1L << 48) - 1;

    private long state;

    SimRandom(long seed) {
        super(seed); // appelle setSeed
        setSeed(seed); // les champs sont remis à zéro après le constructeur parent
    }

    @Override
    public void setSeed(long seed) {
        super.setSeed(seed);
        state = (seed ^ MULTIPLIER) & MASK;
    }

    @Override
    protected int next(int bits) {
        state = (state * MULTIPLIER + 0xBL) & MASK;
        return (int) (state >>> (48 - bits));
    }

    long state() {
        return state;
    }

    void restore(long state) {
        this.state = state;
    }
}
