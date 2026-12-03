package hammerfest.intro;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lecteur minimal d'un SWF de l'introduction ({@link IntroMovie}), sans libGDX : liste d'affichage par profondeur,
 * timelines qui avancent d'une image par cycle (40 par seconde), sauts d'image, clips attachés par script, et
 * scripts d'image portés à la main ({@link IntroScripts}).
 *
 * <p>Règles du lecteur Flash (AVM1) reproduites :</p>
 * <ul>
 *   <li>à chaque cycle, chaque clip qui joue avance d'une image (retour à l'image 1 en fin de timeline s'il en a
 *   plusieurs) ; un clip placé pendant ce cycle reste à son image 1 ; les scripts des images atteintes sont mis en
 *   file (parent avant enfants) et joués une fois tous les clips avancés ;</li>
 *   <li>gotoAndStop / gotoAndPlay met en file le script de l'image visée (la boucle « image 3 : main(), image 4 :
 *   gotoAndPlay(image - 1) » appelle donc main() à chaque cycle) ; en arrière, la liste d'affichage est reconstruite
 *   depuis l'image 1, les objets encore présents (même caractère, même placement) gardent leur état ;</li>
 *   <li>un objet déplacé par script (_x, _alpha…) n'est plus déplacé par sa timeline ;</li>
 *   <li>affecter NaN à une propriété est ignoré ; removeMovieClip ne retire que les clips attachés par script.</li>
 * </ul>
 */
public final class IntroPlayer {

    public final IntroMovie movie;
    /** Préfixe des scripts de ce SWF ({@code intro}, {@code introDesert}). */
    public final String name;
    public final Clip root;
    /** getURL : l'intro est finie (fin du désert, ou clic sur le bouton qui couvre la scène). */
    public boolean finished;
    /** Touche Entrée enfoncée (Key.isDown(13) du script principal). */
    public boolean enterDown;
    public final java.util.Random random = new java.util.Random(4);
    public int cycle;

    private final Deque<Runnable> queue = new ArrayDeque<>();
    private final List<Clip> created = new ArrayList<>();

    public IntroPlayer(IntroMovie movie, String name) {
        this.movie = movie;
        this.name = name;
        root = new Clip(this, 0, movie.sprites.get(0));
        root.name = "_root";
        root.enterFirstFrame();
        runQueue();
        clearCreated();
    }

    /** Un cycle (1/40 s) : avance des timelines puis scripts en file. */
    public void tick() {
        cycle++;
        advance(root);
        clearCreated();
        runQueue();
    }

    private void advance(Clip c) {
        if (c.playing && !c.justCreated) c.nextFrame();
        for (Obj o : new ArrayList<>(c.children.values())) {
            if (o instanceof Clip && o.parent == c) advance((Clip) o);
        }
    }

    private void clearCreated() {
        for (Clip c : created) c.justCreated = false;
        created.clear();
    }

    void queue(Runnable r) {
        queue.add(r);
    }

    private void runQueue() {
        int guard = 0;
        while (!queue.isEmpty() && guard++ < 10_000) queue.poll().run();
    }

    /** Clic sur le bouton de la scène (DefineButton2 557 : getURL, l'intro est passée). */
    public void click(float x, float y) {
        for (Obj o : root.children.values()) {
            if (!(o instanceof ButtonObj)) continue;
            IntroMovie.Button b = ((ButtonObj) o).button;
            float bx = o.tx + b.x, by = o.ty + b.y;
            if (x >= bx && x < bx + b.w && y >= by && y < by + b.h) finished = true;
        }
    }

    Obj create(Clip parent, int ch) {
        IntroMovie.Sprite sp = movie.sprites.get(ch);
        if (sp != null) {
            Clip c = new Clip(this, ch, sp);
            c.parent = parent;
            return c;
        }
        IntroMovie.Shape s = movie.shapes.get(ch);
        if (s != null) return new ShapeObj(s);
        IntroMovie.Text t = movie.texts.get(ch);
        if (t != null) return new TextObj(t);
        IntroMovie.Button b = movie.buttons.get(ch);
        if (b != null) return new ButtonObj(b);
        return null;
    }

    // ------------------------------------------------------------------ objets affichés

    /** Objet de la liste d'affichage : matrice Flash, transformation de couleur, visibilité. */
    public static class Obj {
        public int ch, depth;
        public String name;
        public Clip parent;
        public float a = 1, b, c, d = 1, tx, ty;
        /** Multiplicateurs r, g, b, a puis ajouts r, g, b, a (0..255). */
        public float[] cx = {1, 1, 1, 1, 0, 0, 0, 0};
        public boolean visible = true;
        public Integer clipDepth;
        /** Image de la timeline parente où l'objet a été placé ; -1 : attaché par script. */
        int placedFrame;
        boolean scripted;
        // propriétés décomposées (_xscale, _yscale, _rotation), calculées au premier accès par script
        private boolean decomposed;
        private double xs, ys, rot, skew;

        void setMatrix(float[] m) {
            a = m[0];
            b = m[1];
            c = m[2];
            d = m[3];
            tx = m[4];
            ty = m[5];
            decomposed = false;
        }

        private void decompose() {
            if (decomposed) return;
            xs = Math.sqrt(a * a + b * b);
            ys = Math.sqrt(c * c + d * d);
            rot = Math.atan2(b, a);
            skew = Math.atan2(-c, d) - rot;
            if (a * d - b * c < 0) { // matrice retournée : rangée dans l'échelle verticale
                ys = -ys;
                skew = Math.atan2(c, -d) - rot;
            }
            decomposed = true;
        }

        private void recompose() {
            a = (float) (xs * Math.cos(rot));
            b = (float) (xs * Math.sin(rot));
            c = (float) (-ys * Math.sin(rot + skew));
            d = (float) (ys * Math.cos(rot + skew));
        }

        public double x() {
            return tx;
        }

        public double y() {
            return ty;
        }

        public void setX(double v) {
            if (Double.isNaN(v)) return;
            tx = (float) v;
            scripted = true;
        }

        public void setY(double v) {
            if (Double.isNaN(v)) return;
            ty = (float) v;
            scripted = true;
        }

        public double xscale() {
            decompose();
            return xs * 100;
        }

        public void setXscale(double v) {
            if (Double.isNaN(v)) return;
            decompose();
            xs = v / 100;
            recompose();
            scripted = true;
        }

        public double yscale() {
            decompose();
            return ys * 100;
        }

        public void setYscale(double v) {
            if (Double.isNaN(v)) return;
            decompose();
            ys = v / 100;
            recompose();
            scripted = true;
        }

        /** _rotation en degrés, ramenée entre -180 et 180. */
        public double rotation() {
            decompose();
            return normalize(Math.toDegrees(rot));
        }

        public void setRotation(double v) {
            if (Double.isNaN(v)) return;
            decompose();
            rot = Math.toRadians(normalize(v));
            recompose();
            scripted = true;
        }

        static double normalize(double deg) {
            double r = deg % 360;
            if (r > 180) r -= 360;
            if (r <= -180) r += 360;
            return r;
        }

        public double alpha() {
            return cx[3] * 100;
        }

        public void setAlpha(double v) {
            if (Double.isNaN(v)) return;
            cx = cx.clone();
            cx[3] = (float) (v / 100);
            scripted = true;
        }
    }

    public static final class ShapeObj extends Obj {
        public final IntroMovie.Shape shape;

        ShapeObj(IntroMovie.Shape shape) {
            this.shape = shape;
        }
    }

    public static final class TextObj extends Obj {
        public final IntroMovie.Text text;

        TextObj(IntroMovie.Text text) {
            this.text = text;
        }

        /** Texte affiché : variable du champ (dans le clip parent), sinon texte initial. */
        public String value() {
            if (text.variable != null && !text.variable.isEmpty() && parent != null) {
                Object v = parent.vars.get(text.variable);
                if (v != null) return String.valueOf(v);
            }
            return text.initialText == null ? "" : text.initialText;
        }
    }

    public static final class ButtonObj extends Obj {
        public final IntroMovie.Button button;

        ButtonObj(IntroMovie.Button button) {
            this.button = button;
        }
    }

    /** Clip (DefineSprite) : timeline, enfants par profondeur, variables de script. */
    public static final class Clip extends Obj {
        public final IntroPlayer player;
        public final int spriteId;
        final IntroMovie.Sprite def;
        public int frame;
        public boolean playing = true;
        public final TreeMap<Integer, Obj> children = new TreeMap<>();
        /** Variables ActionScript du clip (nombres en Double, textes en String). */
        public final Map<String, Object> vars = new HashMap<>();
        boolean justCreated;

        Clip(IntroPlayer player, int spriteId, IntroMovie.Sprite def) {
            this.player = player;
            this.spriteId = spriteId;
            this.def = def;
        }

        /** Placement : image 1 appliquée, script de l'image 1 en file ; n'avance pas pendant ce cycle. */
        void enterFirstFrame() {
            frame = 1;
            justCreated = true;
            player.created.add(this);
            queueScript(1);
            apply(1);
        }

        private void queueScript(int f) {
            Runnable r = IntroScripts.frame(player.name, spriteId, f, this);
            if (r != null) player.queue(r);
        }

        void nextFrame() {
            if (def.frameCount <= 1) return;
            if (frame >= def.frameCount) {
                rewind(1);
            } else {
                frame++;
                queueScript(frame);
                apply(frame);
            }
        }

        /** Opérations d'une image : placements, déplacements, retraits. */
        private void apply(int f) {
            if (f < 1 || f > def.frames.size()) return;
            for (IntroMovie.Op op : def.frames.get(f - 1)) {
                Obj cur = children.get(op.depth);
                switch (op.kind) {
                    case IntroMovie.Op.REMOVE -> {
                        if (cur != null && cur.placedFrame >= 0) children.remove(op.depth);
                    }
                    case IntroMovie.Op.PLACE -> place(op, f);
                    default -> {
                        if (cur == null) break;
                        if (op.ch != null && op.ch != cur.ch) { // changement de caractère à cette profondeur
                            Obj o = player.create(this, op.ch);
                            if (o == null) break;
                            o.ch = op.ch;
                            o.depth = op.depth;
                            o.parent = this;
                            o.name = cur.name;
                            o.placedFrame = cur.placedFrame;
                            o.a = cur.a; o.b = cur.b; o.c = cur.c; o.d = cur.d; o.tx = cur.tx; o.ty = cur.ty;
                            o.cx = cur.cx;
                            o.clipDepth = cur.clipDepth;
                            o.scripted = cur.scripted;
                            children.put(op.depth, o);
                            if (o instanceof Clip) ((Clip) o).enterFirstFrame();
                            cur = o;
                        }
                        if (!cur.scripted) {
                            if (op.m != null) cur.setMatrix(op.m);
                            if (op.cx != null) cur.cx = op.cx;
                        }
                        if (op.clipDepth != null) cur.clipDepth = op.clipDepth;
                    }
                }
            }
        }

        private void place(IntroMovie.Op op, int f) {
            if (op.ch == null) return;
            Obj o = player.create(this, op.ch);
            if (o == null) return;
            o.ch = op.ch;
            o.depth = op.depth;
            o.parent = this;
            o.name = op.name;
            o.placedFrame = f;
            if (op.m != null) o.setMatrix(op.m);
            if (op.cx != null) o.cx = op.cx;
            o.clipDepth = op.clipDepth;
            children.put(op.depth, o);
            if (o instanceof Clip) ((Clip) o).enterFirstFrame();
        }

        /**
         * Retour en arrière (gotoAndStop d'une image antérieure, fin de timeline) : état de chaque profondeur à
         * l'image visée rejoué depuis l'image 1 ; objets gardés s'ils ont le même caractère et le même placement.
         */
        private void rewind(int target) {
            Map<Integer, IntroMovie.Op> state = new TreeMap<>();
            Map<Integer, Integer> placed = new HashMap<>();
            Map<Integer, float[]> mats = new HashMap<>();
            Map<Integer, float[]> cxs = new HashMap<>();
            for (int f = 1; f <= target; f++) {
                for (IntroMovie.Op op : def.frames.get(f - 1)) {
                    switch (op.kind) {
                        case IntroMovie.Op.REMOVE -> {
                            state.remove(op.depth);
                            placed.remove(op.depth);
                        }
                        case IntroMovie.Op.PLACE -> {
                            if (op.ch == null) break;
                            state.put(op.depth, op);
                            placed.put(op.depth, f);
                            mats.put(op.depth, op.m);
                            cxs.put(op.depth, op.cx);
                        }
                        default -> {
                            IntroMovie.Op s = state.get(op.depth);
                            if (s == null) break;
                            if (op.ch != null && !op.ch.equals(s.ch)) {
                                IntroMovie.Op copy = new IntroMovie.Op();
                                copy.ch = op.ch;
                                copy.depth = op.depth;
                                copy.name = s.name;
                                copy.clipDepth = s.clipDepth;
                                state.put(op.depth, copy);
                            }
                            if (op.m != null) mats.put(op.depth, op.m);
                            if (op.cx != null) cxs.put(op.depth, op.cx);
                        }
                    }
                }
            }
            frame = target;
            queueScript(target);
            // objets de la timeline : gardés, retirés ou recréés
            for (Obj o : new ArrayList<>(children.values())) {
                if (o.placedFrame < 0) continue; // attaché par script
                IntroMovie.Op s = state.get(o.depth);
                Integer pf = placed.get(o.depth);
                if (s == null || s.ch != o.ch || pf == null || pf != o.placedFrame) children.remove(o.depth);
            }
            for (Map.Entry<Integer, IntroMovie.Op> e : state.entrySet()) {
                int depth = e.getKey();
                IntroMovie.Op s = e.getValue();
                Obj o = children.get(depth);
                if (o == null) {
                    o = player.create(this, s.ch);
                    if (o == null) continue;
                    o.ch = s.ch;
                    o.depth = depth;
                    o.parent = this;
                    o.name = s.name;
                    o.placedFrame = placed.get(depth);
                    o.clipDepth = s.clipDepth;
                    children.put(depth, o);
                    if (mats.get(depth) != null) o.setMatrix(mats.get(depth));
                    if (cxs.get(depth) != null) o.cx = cxs.get(depth);
                    if (o instanceof Clip) ((Clip) o).enterFirstFrame();
                } else if (!o.scripted) {
                    if (mats.get(depth) != null) o.setMatrix(mats.get(depth));
                    o.cx = cxs.get(depth) != null ? cxs.get(depth) : new float[]{1, 1, 1, 1, 0, 0, 0, 0};
                }
            }
        }

        /** gotoAndStop / gotoAndPlay vers l'image {@code f} (1..n ; NaN ou &lt; 1 : image 1). */
        public void gotoFrame(double f, boolean play) {
            int target = Double.isNaN(f) || f < 1 ? 1 : (int) Math.min(f, def.frameCount);
            playing = play;
            if (target == frame) return;
            if (target > frame) {
                for (int i = frame + 1; i <= target; i++) apply(i);
                frame = target;
                queueScript(target);
            } else {
                rewind(target);
            }
        }

        public void gotoAndStop(double f) {
            gotoFrame(f, false);
        }

        public void gotoAndPlay(double f) {
            gotoFrame(f, true);
        }

        public void gotoAndPlay(String label) {
            Integer f = def.labels.get(label);
            if (f != null) gotoFrame(f, true);
        }

        public void stop() {
            playing = false;
        }

        public void play() {
            playing = true;
        }

        /** Enfant nommé (instance), null s'il n'existe pas. */
        public Obj child(String n) {
            for (Obj o : children.values()) if (n.equals(o.name)) return o;
            return null;
        }

        public Clip clip(String n) {
            Obj o = child(n);
            return o instanceof Clip ? (Clip) o : null;
        }

        /** attachMovie : clip exporté {@code export} attaché à la profondeur {@code depth}, nommé {@code n}. */
        public Clip attachMovie(String export, String n, int depth) {
            Integer id = player.movie.exports.get(export);
            if (id == null || player.movie.sprites.get(id) == null) return null; // pas exporté : sans effet
            Clip c = new Clip(player, id, player.movie.sprites.get(id));
            c.parent = this;
            c.ch = id;
            c.depth = depth;
            c.name = n;
            c.placedFrame = -1;
            children.put(depth, c);
            c.frame = 1;
            c.queueScript(1);
            c.apply(1);
            return c;
        }

        /** removeMovieClip : seulement pour un clip attaché par script. */
        public void removeMovieClip() {
            if (placedFrame < 0 && parent != null && parent.children.get(depth) == this) parent.children.remove(depth);
        }

        public double num(String var) {
            Object v = vars.get(var);
            return v instanceof Number ? ((Number) v).doubleValue() : Double.NaN;
        }

        public void set(String var, Object value) {
            vars.put(var, value);
        }
    }
}
