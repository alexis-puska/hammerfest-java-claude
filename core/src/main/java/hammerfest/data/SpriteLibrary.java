package hammerfest.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Description des clips Flash exportés (assets/sprites/&lt;lib&gt;.json), produite par
 * {@code tools/SwfLayout} depuis le XML de JPEXS FFDec.
 *
 * <p>Chaque clip ({@link Clip}) a un nombre d'images et un cadre (origine du clip dans ses PNG,
 * en pixels). Les clips d'entité (ex. {@code hammer_player}) placent à chaque image un sous-clip
 * nommé {@code sub} : c'est lui qui porte l'animation, l'image du clip parent étant l'état
 * (cf. Animator : {@code gotoAndStop(animId+1)} puis lecture de {@code sub}).</p>
 */
public class SpriteLibrary {

    /** Nom d'export (linkage) → id du clip. */
    public Map<String, Integer> symbols = new TreeMap<>();
    /** Id → clip. */
    public Map<Integer, Clip> clips = new TreeMap<>();
    /**
     * Parties nommées d'un symbole pilotées par script ("symbole/nom" → placement dans la 1re image) : corps
     * tourné et yeux de la boule de feu du hurry up…
     */
    public Map<String, Placement> parts = new TreeMap<>();

    public static class Clip {
        public int frames;
        /** Coin haut-gauche du cadre des PNG, relatif à l'origine du clip (pixels, y vers le bas). */
        public float x;
        public float y;
        public float w;
        public float h;
        /** Placement du sous-clip "sub" pour chaque image (null si l'image n'en a pas). */
        public List<Placement> subs = new ArrayList<>();
        /** Première image (1..n) portant un stop() ; 0 = l'animation boucle. */
        public int stopFrame;
        /** Toutes les images (1..n) portant un stop() : un clip relancé par play() s'arrête à la suivante. */
        public List<Integer> stopFrames = new ArrayList<>();
        /** Image (1..n) portant this.removeMovieClip() : le clip disparaît ; 0 = jamais. */
        public int removeFrame;
        /**
         * Image 1 avec play() : attaché puis arrêté par le code (décor e_mc p="0" : mc.stop()), le clip repart quand son
         * script d'image s'exécute, après ce stop() (levier des enfers qui s'allume).
         */
        public boolean playOnAttach;
        /**
         * Rotation (degrés) à chaque image jouée, faite par le script du clip (_rotation -= 8 : yeux en spirale de la
         * fraise assommée) ; null = aucune.
         */
        public Float spin;
        /**
         * Cadre de chaque image en pixels du clip, {xMin, yMin, xMax, yMax} à la suite (SwfLayout.frameBoxes), sans le
         * sous-clip de l'image : _width / _height des collisions (Sprites.clipSize) ; null = inconnu.
         */
        public float[] box;
        /**
         * Clip fait d'une seule forme (bouton posé avec un mode de fusion, sans image exportée) : identifiant de la forme
         * et matrice {a, b, c, d, tx, ty} (twips) de son enregistrement ; PackSprites la dessine. null sinon.
         */
        public Integer shapeId;
        public float[] shapeMatrix;
        /** Images (1..n) vides : entièrement dessinées par leurs couches teintées (rayons d'arme). */
        public List<Integer> blankFrames;
        /**
         * Images réellement jouées en boucle quand une image saute ailleurs par gotoAndPlay avant d'être affichée
         * (flamme de la torche : image 8 → gotoAndPlay(1 ou 2)) ; 0 = toutes les images.
         */
        public int loopLength;
        /** Image où reprend la boucle après le saut (gotoAndPlay("loop") du bouclier : 19) ; 0 ou 1 = début. */
        public int loopStart;
        /**
         * Couches animées par image (index = image - 1, null = aucune) : clips enfants qui jouent tout seuls dans une
         * image figée (étoiles d'un ennemi assommé, ailes du tzongre…), retirés de l'image à l'assemblage et
         * redessinés à leur image courante, dessous ({@link Placement#under}) ou dessus.
         */
        public List<List<Placement>> layers;
        /**
         * Texels de l'atlas par pixel Flash, null = 1 : clip exporté par FFDec avec un zoom (tools/sprites-hd.txt,
         * export-hd.sh) parce que le jeu l'affiche très agrandi (diamant du niveau parfait : 200 % × fenêtre ×2).
         * Le cadre x, y, w, h reste en pixels Flash.
         */
        public Float res;
        /**
         * Image du clip dessinée sous son sous-clip « sub » (décor autour d'une porte animée : tuberculab) ; sinon,
         * une image à sous-clip n'est dessinée que par lui (entités : l'image du clip n'est que leur état).
         */
        public boolean ownImage;

        /** Texels par pixel Flash (1 sans export haute résolution). */
        public float texelScale() {
            return res == null || res <= 0 ? 1f : res;
        }
    }

    /** Clip enfant placé avec une matrice affine Flash (x' = a·x + c·y + tx ; y' = b·x + d·y + ty). */
    public static class Placement {
        public int id;
        /** Clip animé qui joue tout seul en boucle (l'image suit le temps, pas l'entité). */
        public boolean loop;
        /**
         * Boucle du 2e état du clip arrêté par script qui l'emballe (rayon de téléporteur allumé : 3155 image 2,
         * SetManager.showField) ; null = un seul état. Choisie par {@code Sprites.altInnerLoop}.
         */
        public Placement alt;
        /** Couche animée dessinée sous l'image (sinon par-dessus). */
        public boolean under;
        /**
         * Assemblage seulement (PackSprites, effacé ensuite) : une partie fixe de l'image est dessinée par-dessus la
         * couche, qui peut y être entièrement cachée ; null sinon.
         */
        public Boolean covered;
        /**
         * Couche affichée à la demande seulement (absente de l'image : balle de la fraise) : nom de la partie, que
         * l'entité doit demander ({@code Sprites.visiblePart}) ; null = couche toujours dessinée.
         */
        public String part;
        /** Teinte en aplat de la couche (CXFORM : multiplicateurs 0, couleur ajoutée) 0xRRGGBB, null = aucune. */
        public Integer tintRgb;
        /** Opacité de la couche teintée (multiplicateur alpha d'origine). */
        public Float tintAlpha;
        /** Opacité d'une partie à cette image (CXFORM du placement : _alpha), null = opaque. */
        public Float alpha;
        /** Mode de fusion de la couche (8 = addition, 13 = superposition « overlay »), null = normal. */
        public Integer blend;
        public float a = 1;
        public float b;
        public float c;
        public float d = 1;
        public float tx;
        public float ty;
    }

    /** _width / _height du clip (voir FrameSource.clipSize) : taille du dessin de l'état animId à l'image subFrame. */
    public boolean clipSize(String linkage, int animId, int subFrame, double subSx, double subSy, double subRot,
                            double[] out) {
        Clip clip = symbol(linkage);
        if (clip == null || clip.box == null) return false;
        // même choix d'image que draw : gotoAndStop au-delà de la dernière image reste sur la dernière
        if (animId >= clip.subs.size() && !clip.subs.isEmpty()) animId = clip.subs.size() - 1;
        Placement p = animId >= 0 && animId < clip.subs.size() ? clip.subs.get(animId) : null;
        int own = !clip.subs.isEmpty() && animId >= 0 ? animId + 1 : subFrame;
        double[] r = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        addFrameBox(clip, own, 1, 0, 0, 1, 0, 0, r, 0, false); // sous-clip ajouté ci-dessous, à son image
        if (p != null) {
            float a = p.a, b = p.b, c = p.c, d = p.d;
            if (subSx != 1 || subSy != 1 || subRot != 0) { // sub._xscale, _yscale, _rotation (comme draw)
                double rad = Math.toRadians(subRot);
                double A = subSx * Math.cos(rad), B = subSx * Math.sin(rad), C = -subSy * Math.sin(rad), D = subSy * Math.cos(rad);
                a = (float) (p.a * A + p.c * B);
                b = (float) (p.b * A + p.d * B);
                c = (float) (p.a * C + p.c * D);
                d = (float) (p.b * C + p.d * D);
            }
            Clip sc = clips.get(p.id);
            if (sc != null) addFrameBox(sc, p.loop ? 0 : subFrame, a, b, c, d, p.tx, p.ty, r, 1, true);
        }
        if (r[0] > r[2]) return false;
        out[0] = r[2] - r[0];
        out[1] = r[3] - r[1];
        return true;
    }

    /**
     * Ajoute à {@code r} le cadre de l'image {@code frame} (1..n ; 0 = toutes : clip qui joue seul) du clip {@code c},
     * transformé par la matrice (a…ty), puis celui de son propre sous-clip à cette image si {@code withSubs}.
     */
    private void addFrameBox(Clip c, int frame, float a, float b, float cc,
                                    float d, float tx, float ty, double[] r, int depth, boolean withSubs) {
        if (c.box == null || depth > 4) return;
        int n = c.box.length / 4;
        int from = frame <= 0 ? 0 : Math.min(Math.max(frame, 1), n) - 1, to = frame <= 0 ? n - 1 : from;
        for (int f = from; f <= to; f++) {
            float x0 = c.box[f * 4], y0 = c.box[f * 4 + 1], x1 = c.box[f * 4 + 2], y1 = c.box[f * 4 + 3];
            if (x0 != 0 || y0 != 0 || x1 != 0 || y1 != 0) {
                float[] xs = {x0, x1, x0, x1}, ys = {y0, y0, y1, y1};
                for (int k = 0; k < 4; k++) {
                    double X = a * xs[k] + cc * ys[k] + tx, Y = b * xs[k] + d * ys[k] + ty;
                    r[0] = Math.min(r[0], X);
                    r[1] = Math.min(r[1], Y);
                    r[2] = Math.max(r[2], X);
                    r[3] = Math.max(r[3], Y);
                }
            }
            Placement q = withSubs && c.subs != null && f < c.subs.size() ? c.subs.get(f) : null;
            Clip qc = q == null ? null : clips.get(q.id);
            if (qc != null) { // sous-clip de cette image (état figé ou boucle) : toutes ses images
                addFrameBox(qc, 0, a * q.a + cc * q.b, b * q.a + d * q.b, a * q.c + cc * q.d, b * q.c + d * q.d,
                        a * q.tx + cc * q.ty + tx, b * q.tx + d * q.ty + ty, r, depth + 1, true);
            }
        }
    }

    public Clip symbol(String linkage) {
        Integer id = symbols.get(linkage);
        return id == null ? null : clips.get(id);
    }
}
