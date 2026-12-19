package hammerfest.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Affine2;
import com.badlogic.gdx.utils.Disposable;
import hammerfest.data.SpriteLibrary;
import hammerfest.json.Jsons;
import hammerfest.sim.FrameSource;

import java.util.HashMap;
import java.util.Map;

/**
 * Clips Flash exportés (assets/sprites/&lt;lib&gt;.json + .atlas) et leur dessin.
 * Reproduit l'empilement Flash : clip de l'entité (image = état) → sous-clip "sub" (image = animation),
 * avec la matrice de placement, l'échelle/le retournement de l'entité et le cadre des PNG.
 */
public class Sprites implements Disposable, FrameSource {

    private final Map<String, SpriteLibrary> libs = new HashMap<>();
    /** Atlas chargés (textures sur la carte graphique). */
    private final Map<String, TextureAtlas> atlases = new HashMap<>();
    private final Map<String, TextureAtlas.AtlasRegion[]> regionCache = new HashMap<>();
    private final Affine2 affine = new Affine2();

    // ------------------------------------------------------------------ chargement à la demande
    /**
     * Bibliothèques dont l'atlas n'est chargé qu'au premier besoin, puis libéré s'il ne sert plus (variantes du
     * joueur : 54 atlas pour 1 à 4 portées ; ending : fin du jeu). Leur JSON, petit, est lu tout de suite.
     */
    private final java.util.Set<String> lazyLibs = new java.util.HashSet<>();
    /** Chargements en cours : pages PNG décodées dans un fil à part, textures créées sur le fil de rendu ({@link #update}). */
    private final Map<String, java.util.concurrent.Future<Pending>> loading = new HashMap<>();
    /** Bibliothèques dont le chargement a échoué : pas de nouvel essai à chaque image. */
    private final java.util.Set<String> failed = new java.util.HashSet<>();
    /** Dernière image ({@link #update}) où chaque bibliothèque à la demande a servi. */
    private final Map<String, long[]> lastUse = new HashMap<>();
    /** Bibliothèques candidates de chaque nom exporté, dans l'ordre de {@link #LOOKUP_ORDER}. */
    private final Map<String, String[]> candidates = new HashMap<>();
    private java.util.concurrent.ExecutorService loader;
    private long frame;
    private volatile boolean disposed;
    /** Images ({@link #update}) sans usage avant de libérer un atlas à la demande (10 s à 60 images/s). */
    public static final int RELEASE_AFTER_FRAMES = 600;
    /**
     * Charge sans attendre (bloquant) l'atlas demandé : première image d'une partie, pour ne pas afficher le clip de
     * repli du joueur pendant le chargement de sa variante.
     */
    public boolean syncLoad;

    /**
     * Pages d'un atlas lues et décodées hors du fil de rendu, en attente de leurs textures : page compressée DXT5 ou ETC2
     * (.zktx, voir {@link Zktx}) si elle existe, sinon le PNG décodé.
     */
    private static final class Pending {
        final TextureAtlas.TextureAtlasData data;
        final com.badlogic.gdx.graphics.TextureData[] pages;

        Pending(TextureAtlas.TextureAtlasData data, com.badlogic.gdx.graphics.TextureData[] pages) {
            this.data = data;
            this.pages = pages;
        }

        void dispose() {
            for (com.badlogic.gdx.graphics.TextureData t : pages) {
                if (t != null && t.getType() == com.badlogic.gdx.graphics.TextureData.TextureDataType.Pixmap
                        && t.isPrepared()) t.consumePixmap().dispose();
            }
        }
    }

    /**
     * Page compressée (DXT5, ou ETC2 dans le paquet Raspberry Pi) livrée à côté du PNG d'une page d'atlas
     * (anims3.png → anims3.zktx), sinon null.
     */
    static FileHandle compressedPage(FileHandle png) {
        FileHandle z = png.sibling(png.nameWithoutExtension() + ".zktx");
        return z.exists() ? z : null;
    }

    /** Données d'une page, prêtes à créer la texture (lecture et décodage, sans OpenGL). */
    private static com.badlogic.gdx.graphics.TextureData preparePage(FileHandle png) {
        FileHandle z = compressedPage(png);
        com.badlogic.gdx.graphics.TextureData t = z != null ? new ZktxTextureData(z)
                : new com.badlogic.gdx.graphics.glutils.PixmapTextureData(new com.badlogic.gdx.graphics.Pixmap(png), null, false, true);
        if (!t.isPrepared()) t.prepare(); // PixmapTextureData : déjà prêt (prepare() lèverait une exception)
        return t;
    }

    /** Bibliothèques toutes chargées tout de suite (frigo, quêtes). */
    public Sprites(String... names) {
        this(names, new String[0]);
    }

    /**
     * @param eager bibliothèques chargées tout de suite et gardées (anims, gfx)
     * @param lazy  bibliothèques chargées au premier besoin et libérées quand elles ne servent plus
     */
    public Sprites(String[] eager, String[] lazy) {
        for (String name : eager) {
            if (readLibrary(name) && atlasFile(name).exists()) atlases.put(name, build(decode(name)));
        }
        for (String name : lazy) {
            if (readLibrary(name) && atlasFile(name).exists()) lazyLibs.add(name);
        }
    }

    private boolean readLibrary(String name) {
        FileHandle json = Gdx.files.internal("sprites/" + name + ".json");
        if (!json.exists()) return false;
        libs.put(name, Jsons.read(json.readString("UTF-8"), SpriteLibrary.class));
        return true;
    }

    private static FileHandle atlasFile(String name) {
        return Gdx.files.internal("sprites/" + name + ".atlas");
    }

    /**
     * L'atlas de la bibliothèque est-il prêt à dessiner ? Sinon, pour une bibliothèque à la demande, lance son
     * chargement (ou le fait tout de suite avec {@link #syncLoad}) : l'appelant dessine son repli en attendant.
     */
    private boolean ready(String lib) {
        if (atlases.containsKey(lib)) {
            long[] use = lastUse.get(lib);
            if (use != null) use[0] = frame;
            return true;
        }
        if (!lazyLibs.contains(lib) || failed.contains(lib) || disposed) return false;
        java.util.concurrent.Future<Pending> f = loading.get(lib);
        if (f == null) {
            if (loader == null) {
                loader = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(r, "hammerfest-atlas");
                    t.setDaemon(true);
                    return t;
                });
            }
            f = loader.submit(() -> decode(lib));
            loading.put(lib, f);
        }
        if (syncLoad) {
            finish(lib, f);
            return atlases.containsKey(lib);
        }
        return false;
    }

    /** Fil de chargement : lecture du .atlas et des pages (compressées dézippées ou PNG décodés), sans appel OpenGL. */
    private Pending decode(String lib) {
        TextureAtlas.TextureAtlasData data = new TextureAtlas.TextureAtlasData(atlasFile(lib), atlasFile(lib).parent(), false);
        com.badlogic.gdx.graphics.TextureData[] pages = new com.badlogic.gdx.graphics.TextureData[data.getPages().size];
        Pending p = new Pending(data, pages);
        try {
            for (int i = 0; i < pages.length && !disposed; i++) {
                pages[i] = preparePage(data.getPages().get(i).textureFile);
            }
        } catch (RuntimeException e) {
            p.dispose();
            throw e;
        }
        if (disposed) { // Sprites libéré pendant le décodage : rien à garder
            p.dispose();
            return null;
        }
        return p;
    }

    /** Fil de rendu : textures des pages décodées puis atlas (attend la fin du décodage si besoin). */
    private void finish(String lib, java.util.concurrent.Future<Pending> f) {
        loading.remove(lib);
        Pending p;
        try {
            p = f.get();
        } catch (Exception e) {
            failed.add(lib);
            if (Gdx.app != null) Gdx.app.error("Sprites", "atlas " + lib + " non chargé", e);
            return;
        }
        if (p == null) return; // Sprites libéré
        atlases.put(lib, build(p));
        lastUse.put(lib, new long[]{frame});
    }

    /**
     * Atlas isolé chargé tout de suite (pages compressées si présentes, sinon PNG), hors des bibliothèques de sprites :
     * l'appelant le libère (introduction).
     */
    public static TextureAtlas loadAtlas(FileHandle atlas) {
        TextureAtlas.TextureAtlasData data = new TextureAtlas.TextureAtlasData(atlas, atlas.parent(), false);
        com.badlogic.gdx.graphics.TextureData[] pages = new com.badlogic.gdx.graphics.TextureData[data.getPages().size];
        Pending p = new Pending(data, pages);
        try {
            for (int i = 0; i < pages.length; i++) pages[i] = preparePage(data.getPages().get(i).textureFile);
        } catch (RuntimeException e) {
            p.dispose();
            throw e;
        }
        return build(p);
    }

    /** Fil de rendu : textures des pages préparées (envoyées à la carte graphique, données libérées) puis atlas. */
    private static TextureAtlas build(Pending p) {
        com.badlogic.gdx.utils.Array<TextureAtlas.TextureAtlasData.Page> pages = p.data.getPages();
        for (int i = 0; i < pages.size; i++) pages.get(i).texture = new com.badlogic.gdx.graphics.Texture(p.pages[i]);
        return new TextureAtlas(p.data);
    }

    /**
     * À appeler à chaque image sur le fil de rendu, avant de dessiner : termine au plus un chargement prêt (pour
     * étaler l'envoi des textures) et libère les atlas à la demande inutilisés depuis {@link #RELEASE_AFTER_FRAMES}
     * images.
     */
    public void update() {
        frame++;
        String done = null;
        for (Map.Entry<String, java.util.concurrent.Future<Pending>> e : loading.entrySet()) {
            if (e.getValue().isDone()) {
                done = e.getKey();
                break;
            }
        }
        if (done != null) finish(done, loading.get(done));
        java.util.Iterator<Map.Entry<String, long[]>> it = lastUse.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, long[]> e = it.next();
            if (frame - e.getValue()[0] <= RELEASE_AFTER_FRAMES) continue;
            TextureAtlas a = atlases.remove(e.getKey());
            if (a != null) a.dispose();
            String prefix = e.getKey() + "/";
            regionCache.keySet().removeIf(k -> k.startsWith(prefix));
            it.remove();
        }
    }

    /** Prépare l'atlas du clip sans le dessiner (variantes de SoccerFest, qui ne durent qu'un instant). */
    public void prefetch(String linkage) {
        String lib = libOf(linkage);
        if (lib != null) ready(lib);
    }

    /** Bibliothèques dont l'atlas est chargé (mesures, tests). */
    public java.util.Set<String> loadedLibraries() {
        return java.util.Collections.unmodifiableSet(atlases.keySet());
    }

    /** Décalage vertical du sous-clip "sub" à l'image {@code frame} (1..n) du clip, 0 si aucun. */
    public float subOffsetY(String linkage, int frame) {
        String lib = libOf(linkage);
        if (lib == null) return 0;
        SpriteLibrary.Clip clip = libs.get(lib).symbol(linkage);
        if (frame < 1 || frame > clip.subs.size() || clip.subs.get(frame - 1) == null) return 0;
        return clip.subs.get(frame - 1).ty;
    }

    /**
     * Le clip est-il exporté et dessinable tout de suite ? Pour un clip d'une bibliothèque à la demande pas encore
     * chargée : false, et son chargement est lancé (l'appelant dessine son repli quelques images).
     */
    public boolean has(String linkage) {
        String lib = libOf(linkage);
        return lib != null && ready(lib);
    }

    public boolean available() {
        return !atlases.isEmpty();
    }

    /**
     * Ordre de recherche d'un nom exporté par plusieurs bibliothèques. Le jeu d'origine est un seul game.swf (swfmake :
     * _gfx, _editor, _anims, _sounds, _ending fusionnés) et, pour un nom exporté deux fois, le lecteur Flash garde le
     * dernier ExportAssets. Seul cas qui diffère : « statue », grande statue banane ninja dans anims (export n° 132
     * de game.swf) et petite statue de gfx (export n° 161, celle qui s'affiche) : décor des niveaux du temple et de
     * l'enfer (dimension du niveau 54). « partExplosion » est le même clip dans anims et ending.
     */
    static final String[] LOOKUP_ORDER = {"gfx", "ending", "anims"};

    /**
     * Bibliothèque contenant le symbole, ou null. Exporté par plusieurs, la première de {@link #LOOKUP_ORDER} dont
     * l'atlas est chargé, sinon la première : « partExplosion » (même clip dans anims et ending) est pris dans anims
     * tant qu'ending, chargé à la demande, n'est pas là.
     */
    private String libOf(String linkage) {
        String[] c = candidates.computeIfAbsent(linkage, k -> {
            java.util.List<String> out = new java.util.ArrayList<>();
            for (String name : LOOKUP_ORDER) {
                SpriteLibrary l = libs.get(name);
                if (l != null && l.symbols.containsKey(k)) out.add(name);
            }
            for (Map.Entry<String, SpriteLibrary> e : libs.entrySet()) { // variantes du joueur…
                if (!out.contains(e.getKey()) && e.getValue().symbols.containsKey(k)) out.add(e.getKey());
            }
            return out.toArray(new String[0]);
        });
        if (c.length == 0) return null;
        for (String name : c) if (atlases.containsKey(name)) return name;
        return c[0];
    }

    /**
     * {images, image du removeMovieClip() (0 = absent), images portant un stop()...} du clip,
     * pour les décors animés.
     */
    @Override
    public boolean playsOnAttach(String linkage) {
        String lib = libOf(linkage);
        SpriteLibrary.Clip clip = lib == null ? null : libs.get(lib).symbol(linkage);
        return clip != null && clip.playOnAttach;
    }

    public int[] playInfo(String linkage) {
        String lib = libOf(linkage);
        if (lib == null) return new int[]{1, 0};
        SpriteLibrary.Clip clip = libs.get(lib).symbol(linkage);
        int[] out = new int[2 + clip.stopFrames.size()];
        out[0] = clip.frames;
        out[1] = clip.removeFrame;
        for (int i = 0; i < clip.stopFrames.size(); i++) out[2 + i] = clip.stopFrames.get(i);
        return out;
    }

    @Override
    public int frames(String linkage, int animId) {
        String lib = libOf(linkage);
        if (lib == null) return FrameSource.DEFAULT.frames(linkage, animId);
        SpriteLibrary l = libs.get(lib);
        SpriteLibrary.Clip clip = l.symbol(linkage);
        if (animId >= 0 && animId < clip.subs.size() && clip.subs.get(animId) != null && !clip.subs.get(animId).loop) {
            SpriteLibrary.Clip sub = l.clips.get(clip.subs.get(animId).id);
            return sub == null ? 1 : sub.frames;
        }
        return clip.frames;
    }

    @Override
    public boolean clipSize(String linkage, int animId, int subFrame, double subSx, double subSy, double subRot,
                            double[] out) {
        String lib = libOf(linkage);
        return lib != null && libs.get(lib).clipSize(linkage, animId, subFrame, subSx, subSy, subRot, out);
    }

    @Override
    public int enterFrame(String linkage, int animId, int frame) {
        String lib = libOf(linkage);
        if (lib == null) return frame;
        SpriteLibrary l = libs.get(lib);
        SpriteLibrary.Clip clip = l.symbol(linkage);
        if (animId < 0 || animId >= clip.subs.size() || clip.subs.get(animId) == null || clip.subs.get(animId).loop) return frame;
        SpriteLibrary.Clip sub = l.clips.get(clip.subs.get(animId).id);
        // image de saut (gotoAndPlay dans son script) : jamais affichée, la lecture reprend à loopStart
        if (sub == null || sub.loopLength <= 0 || frame != sub.loopLength + 1) return frame;
        return Math.max(1, Math.min(sub.loopStart, sub.loopLength));
    }

    /**
     * Dessine l'image {@code subFrame} (1..n) de l'état {@code animId} du clip {@code linkage}, à la position
     * Flash (x, y) (y vers le bas) dans un monde de hauteur {@code worldHeight}.
     *
     * @return false si le clip n'est pas disponible
     */
    public boolean draw(SpriteBatch batch, String linkage, int animId, int subFrame,
                        float x, float y, float scaleX, float scaleY, float worldHeight) {
        return draw(batch, linkage, animId, subFrame, x, y, scaleX, scaleY, 0, worldHeight);
    }

    /** Nombre d'images d'un clip qui boucle tout seul (sans l'image de saut gotoAndPlay). */
    static int loopFrames(SpriteLibrary.Clip c) {
        if (c == null) return 1;
        return Math.max(1, c.loopLength > 0 ? Math.min(c.loopLength, c.frames) : c.frames);
    }

    /**
     * Image d'un clip qui joue tout seul : en boucle depuis {@link #animClock}, ou une fois depuis {@link #stateClock}
     * puis figé sur son premier stop().
     */
    int loopFrame(SpriteLibrary.Clip c) {
        long clock = stateClock >= 0 && c != null && c.stopFrame > 1 ? stateClock : animClock;
        return clipFrame(c, hammerfest.sim.Const.clipAge(clock)); // 40 images/s, comme le SWF d'origine
    }

    /**
     * Âge (images Flash) d'une couche qui joue une seule fois, posée en cours d'animation : elle commence à l'image où
     * le parent la pose (éclats de l'apparition de Tuberculoz, pirouette d'Igor inactif), pas à l'apparition de
     * l'entité. -1 = suivre l'horloge : couche en boucle, image fixe, ou couche encore là à la dernière image, qui reste
     * affichée pendant que la couche continue.
     */
    static int layerAge(SpriteLibrary.Clip image, int frameIndex, SpriteLibrary.Placement p, SpriteLibrary.Clip layer) {
        if (layer.stopFrame <= 1 || image.frames <= 1 || hasLayer(image, image.frames - 1, p.id)) return -1;
        int start = frameIndex;
        while (start > 0 && hasLayer(image, start - 1, p.id)) start--;
        return frameIndex - start;
    }

    private static boolean hasLayer(SpriteLibrary.Clip image, int frameIndex, int id) {
        java.util.List<SpriteLibrary.Placement> l = frameIndex < image.layers.size() ? image.layers.get(frameIndex) : null;
        if (l != null) for (SpriteLibrary.Placement p : l) if (p.id == id) return true;
        return false;
    }

    /** Image d'un clip joué depuis {@code age} cycles : figé sur son premier stop(), ou en boucle (reprise à loopStart). */
    public static int clipFrame(SpriteLibrary.Clip c, long age) {
        if (c != null && c.stopFrame > 1 && age + 1 >= c.stopFrame) return c.stopFrame;
        int n = loopFrames(c);
        int start = c == null ? 1 : Math.max(1, Math.min(c.loopStart, n));
        if (age < n) return (int) age + 1;
        return start + (int) ((age - n) % (n - start + 1));
    }

    /**
     * Rotation (degrés) du sous-clip « sub » de l'image dessinée (lame de la scie) : il est dessiné à part, tourné,
     * sous l'image (évidée à l'assemblage, voir PackSprites.CUT_INNER) ; NaN = aucune.
     */
    public float innerRotation = Float.NaN;

    /** Retourne horizontalement le clip en boucle emboîté (View.attachField : skin.sub._xscale *= -1). */
    public boolean flipInnerLoop;

    /** Boucle emboîtée sur son 2e état quand il existe (rayon de téléporteur allumé, {@link SpriteLibrary.Placement#alt}). */
    public boolean altInnerLoop;

    /** Teinte des couches en aplat (rayons d'arme), créée à la première utilisation (contexte GL). */
    private TintShader tintShader;

    /** Horloge (cycles de jeu) des clips qui jouent en boucle tout seuls ({@link SpriteLibrary.Placement#loop}). */
    public long animClock;

    /**
     * Âge (cycles de jeu) de l'état affiché de l'entité : départ des clips qui ne jouent qu'une fois (grimace de
     * l'abricot qui réfléchit), recréés par Flash à chaque changement d'état ; -1 = {@link #animClock}.
     */
    public long stateClock = -1;

    /** Couches affichées à la demande que l'entité dessinée montre ({@link SpriteLibrary.Placement#part}). */
    public final java.util.Set<String> visibleParts = new java.util.HashSet<>();

    /** Variante avec _rotation (degrés, sens horaire comme Flash). */
    public boolean draw(SpriteBatch batch, String linkage, int animId, int subFrame,
                        float x, float y, float scaleX, float scaleY, float rotationDeg, float worldHeight) {
        return draw(batch, linkage, animId, subFrame, x, y, scaleX, scaleY, rotationDeg, worldHeight, null, 0);
    }

    /**
     * Variante avec déformation du sous-clip "sub" ({@code subT[off..off+4]} : décalage x, y, échelles x, y,
     * rotation en degrés), comme sub._x/_y/_xscale/_yscale/_rotation du code d'origine ; null = aucune.
     */
    public boolean draw(SpriteBatch batch, String linkage, int animId, int subFrame,
                        float x, float y, float scaleX, float scaleY, float rotationDeg, float worldHeight,
                        float[] subT, int off) {
        String lib = libOf(linkage);
        if (lib == null || !ready(lib)) return false;
        SpriteLibrary l = libs.get(lib);
        int symbolId = l.symbols.get(linkage);
        SpriteLibrary.Clip clip = l.clips.get(symbolId);

        // gotoAndStop au-delà de la dernière image : Flash reste sur la dernière (scie : un seul état)
        if (animId >= clip.subs.size() && !clip.subs.isEmpty()) animId = clip.subs.size() - 1;
        SpriteLibrary.Placement p = animId >= 0 && animId < clip.subs.size() ? clip.subs.get(animId) : null;
        // Effet joué image par image (animId < 0) dont le dessin est porté par l'enfant « sub » (flèche d'entrée
        // hammer_fx_enter) : les images du parent ne sont pas assemblées, on dessine le sous-clip placé à cette image
        boolean playedSub = false;
        boolean timeline = false; // image qui avance avec l'animation de l'entité (et non état figé)
        if (animId < 0 && !clip.subs.isEmpty() && subFrame >= 1 && subFrame <= clip.subs.size()
                && region(lib, symbolId, Math.min(subFrame, clip.frames) - 1) == null) {
            p = clip.subs.get(subFrame - 1);
            playedSub = p != null;
        }
        int imageId;
        int frame;
        SpriteLibrary.Clip image;
        // Matrice clip → entité (identité si pas de sous-clip)
        float a = 1, b = 0, c = 0, d = 1, tx = 0, ty = 0;
        if (p != null) {
            if (clip.ownImage) { // décor autour du sous-clip (tuberculab), dessiné dessous
                TextureAtlas.AtlasRegion own = region(lib, symbolId, Math.min(Math.max(animId, 0), clip.frames - 1));
                if (own != null) emit(batch, own, clip, 1, 0, 0, 1, 0, 0, x, y, scaleX, scaleY, rotationDeg, worldHeight);
            }
            imageId = p.id;
            image = l.clips.get(p.id);
            frame = p.loop ? loopFrame(image) : playedSub ? 1 : subFrame;
            timeline = !p.loop && !playedSub;
            a = p.a; b = p.b; c = p.c; d = p.d; tx = p.tx; ty = p.ty;
            if (subT != null) {
                double r = Math.toRadians(subT[off + 4]);
                float sx = subT[off + 2], sy = subT[off + 3];
                float ca = (float) Math.cos(r), sa = (float) Math.sin(r);
                // Flash : a = sx·cos, b = sx·sin, c = -sy·sin, d = sy·cos, composé à la position d'origine
                float A = sx * ca, B = sx * sa, C = -sy * sa, D = sy * ca;
                float na = a * A + c * B, nb = b * A + d * B, nc = a * C + c * D, nd = b * C + d * D;
                a = na; b = nb; c = nc; d = nd;
                tx += subT[off];
                ty += subT[off + 1];
            }
        } else {
            // Pas de sous-clip à cette image : si le clip a des états (image = état), on affiche l'état ;
            // sinon le clip est sa propre animation (tirs, effets…) et on suit subFrame.
            imageId = symbolId;
            image = clip;
            frame = !clip.subs.isEmpty() && animId >= 0 ? animId + 1 : subFrame;
        }
        if (image == null) return false;
        // Image dont le sous-clip joue tout seul en boucle (tourbillon des portails…) : on descend dans ce clip
        int fi = Math.min(Math.max(frame, 1), image.frames) - 1;
        SpriteLibrary.Placement inner = image.subs != null && fi < image.subs.size() ? image.subs.get(fi) : null;
        if (altInnerLoop && inner != null && inner.alt != null && l.clips.containsKey(inner.alt.id)) inner = inner.alt;
        if (inner != null && inner.loop && l.clips.containsKey(inner.id)) {
            SpriteLibrary.Clip in = l.clips.get(inner.id);
            float na = a * inner.a + c * inner.b, nb = b * inner.a + d * inner.b;
            float nc = a * inner.c + c * inner.d, nd = b * inner.c + d * inner.d;
            float ntx = a * inner.tx + c * inner.ty + tx, nty = b * inner.tx + d * inner.ty + ty;
            if (flipInnerLoop) { // sub._xscale *= -1 (portail contre un mur à droite)
                na = -na;
                nb = -nb;
            }
            a = na; b = nb; c = nc; d = nd; tx = ntx; ty = nty;
            imageId = inner.id;
            image = in;
            frame = loopFrame(in);
            timeline = false;
        }
        if (!Float.isNaN(innerRotation) && inner != null && !inner.loop && l.clips.containsKey(inner.id)) {
            // sous-clip tourné sur lui-même, dessiné d'abord (il est sous les autres couches de l'image)
            SpriteLibrary.Clip ic = l.clips.get(inner.id);
            TextureAtlas.AtlasRegion ir = region(lib, inner.id, 0);
            if (ir != null) {
                double r = Math.toRadians(innerRotation);
                float cr = (float) Math.cos(r), sr = (float) Math.sin(r);
                float ia = inner.a * cr + inner.c * sr, ib = inner.b * cr + inner.d * sr;
                float ic2 = -inner.a * sr + inner.c * cr, id = -inner.b * sr + inner.d * cr;
                emit(batch, ir, ic, a * ia + c * ib, b * ia + d * ib, a * ic2 + c * id, b * ic2 + d * id,
                        a * inner.tx + c * inner.ty + tx, b * inner.tx + d * inner.ty + ty,
                        x, y, scaleX, scaleY, rotationDeg, worldHeight);
            }
        }
        int li = Math.min(Math.max(frame, 1), image.frames) - 1;
        java.util.List<SpriteLibrary.Placement> layers = image.layers != null && li < image.layers.size() ? image.layers.get(li) : null;
        if (layers != null) drawLayers(batch, lib, l, layers, timeline ? image : null, li, true, a, b, c, d, tx, ty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
        TextureAtlas.AtlasRegion region = region(lib, imageId, li);
        if (region == null) {
            // image vidée à l'assemblage (Clip.blankFrames) : seules ses couches teintées la dessinent (rayons d'arme)
            if (layers == null) return false;
            drawLayers(batch, lib, l, layers, timeline ? image : null, li, false, a, b, c, d, tx, ty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
            return true;
        }
        emit(batch, region, image, a, b, c, d, tx, ty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
        if (layers != null) drawLayers(batch, lib, l, layers, timeline ? image : null, li, false, a, b, c, d, tx, ty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
        return true;
    }

    /**
     * Couches animées d'une image (dessous ou dessus), chacune à son image : horloge de l'entité, ou position dans
     * l'animation {@code timeline} à l'image {@code li} (null : état figé).
     */
    private void drawLayers(SpriteBatch batch, String lib, SpriteLibrary l, java.util.List<SpriteLibrary.Placement> layers,
                            SpriteLibrary.Clip timeline, int li, boolean under, float a, float b, float c, float d, float tx, float ty,
                            float x, float y, float scaleX, float scaleY, float rotationDeg, float worldHeight) {
        for (SpriteLibrary.Placement p : layers) {
            if (p.under != under) continue;
            if (p.part != null && !visibleParts.contains(p.part)) continue; // affichée à la demande seulement
            SpriteLibrary.Clip lc = l.clips.get(p.id);
            if (lc == null) continue;
            int age = timeline == null ? -1 : layerAge(timeline, li, p, lc);
            int shown = age < 0 ? loopFrame(lc) : clipFrame(lc, age);
            TextureAtlas.AtlasRegion r = region(lib, p.id, Math.min(Math.max(shown, 1), lc.frames) - 1);
            if (r == null) continue;
            com.badlogic.gdx.graphics.glutils.ShaderProgram before = null;
            com.badlogic.gdx.graphics.Color color = null;
            if (p.tintRgb != null) { // aplat de couleur (CXFORM d'origine : multiplicateurs 0, couleur ajoutée)
                if (tintShader == null) tintShader = new TintShader();
                before = batch.getShader();
                color = batch.getColor().cpy();
                if (tintShader.forTint(batch, (100 << 24) | p.tintRgb) == null) before = null;
                batch.setColor(color.r, color.g, color.b, color.a * (p.tintAlpha == null ? 1 : p.tintAlpha));
            }
            float pa = p.a, pb = p.b, pc = p.c, pd = p.d;
            if (lc.spin != null) { // rotation faite par le script du clip à chaque image (yeux en spirale)
                double t = Math.toRadians(lc.spin * hammerfest.sim.Const.clipAge(animClock));
                float cos = (float) Math.cos(t), sin = (float) Math.sin(t);
                pa = p.a * cos + p.c * sin;
                pb = p.b * cos + p.d * sin;
                pc = p.c * cos - p.a * sin;
                pd = p.d * cos - p.b * sin;
            }
            float ma = a * pa + c * pb, mb = b * pa + d * pb, mc = a * pc + c * pd, md = b * pc + d * pd;
            float mtx = a * p.tx + c * p.ty + tx, mty = b * p.tx + d * p.ty + ty;
            if (p.blend != null) { // mode de fusion de Flash : addition ou superposition (BlendShader)
                drawBlended(batch, p.blend, r, lc, ma, mb, mc, md, mtx, mty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
            } else {
                emit(batch, r, lc, ma, mb, mc, md, mtx, mty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
            }
            if (color != null) {
                if (before != null) batch.setShader(before);
                batch.setColor(color);
            }
        }
    }

    private BlendShader blendShader;

    /**
     * Couche posée avec un mode de fusion : addition (8 : couleur × alpha ajoutée au fond, le noir ne change rien) ou
     * superposition (13 : deux passes de BlendShader). Shader et mélange du lot rétablis ensuite.
     */
    private void drawBlended(SpriteBatch batch, int blend, TextureAtlas.AtlasRegion r, SpriteLibrary.Clip lc, float a,
                             float b, float c, float d, float tx, float ty, float x, float y, float scaleX, float scaleY,
                             float rotationDeg, float worldHeight) {
        int src = batch.getBlendSrcFunc(), dst = batch.getBlendDstFunc();
        com.badlogic.gdx.graphics.glutils.ShaderProgram shader = batch.getShader();
        if (blend == 8) {
            batch.setBlendFunction(com.badlogic.gdx.graphics.GL20.GL_SRC_ALPHA, com.badlogic.gdx.graphics.GL20.GL_ONE);
            emit(batch, r, lc, a, b, c, d, tx, ty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
        } else {
            if (blendShader == null) blendShader = new BlendShader();
            if (blendShader.darken() != null && blendShader.lighten() != null) {
                batch.setShader(blendShader.darken());
                batch.setBlendFunction(com.badlogic.gdx.graphics.GL20.GL_DST_COLOR, com.badlogic.gdx.graphics.GL20.GL_ZERO);
                emit(batch, r, lc, a, b, c, d, tx, ty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
                batch.setShader(blendShader.lighten());
                batch.setBlendFunction(com.badlogic.gdx.graphics.GL20.GL_ONE_MINUS_DST_COLOR, com.badlogic.gdx.graphics.GL20.GL_ONE);
                emit(batch, r, lc, a, b, c, d, tx, ty, x, y, scaleX, scaleY, rotationDeg, worldHeight);
            }
        }
        batch.setShader(shader);
        batch.setBlendFunction(src, dst);
    }

    /**
     * Hauteur en pixels Flash de l'image d'origine de la région, dont le haut est au cadre du clip (image.y) : le
     * cadre lui-même à 100 % ; la hauteur du PNG / res en haute résolution, car FFDec arrondit la taille zoomée
     * (diamant ×4 : 167 texels pour 42 px), et l'offsetY de l'atlas compte depuis le bas de ce PNG.
     */
    private static float imageHeight(SpriteLibrary.Clip image, TextureAtlas.AtlasRegion region) {
        float r = image.texelScale();
        return r == 1f ? image.h : region.originalHeight / r;
    }

    /** Dessine la région {@code region} du clip {@code image} : matrice clip → entité (a…ty), puis entité → monde. */
    private void emit(SpriteBatch batch, TextureAtlas.AtlasRegion region, SpriteLibrary.Clip image,
                      float a, float b, float c, float d, float tx, float ty,
                      float x, float y, float scaleX, float scaleY, float rotationDeg, float worldHeight) {

        // Point (u, v) de la région (v vers le haut, origine en bas à gauche de l'image complète) :
        //   clip :   X = image.x + u,  Y = image.y + image.h - v
        //   entité : X' = a·X + c·Y + tx,  Y' = b·X + d·Y + ty
        //   monde :  xw = x + scaleX·X',  yw = y + scaleY·Y',  puis gdx : (xw, H - yw)
        //   rotation Flash (y vers le bas) : xw = x + cos·sx·X' - sin·sy·Y',  yw = y + sin·sx·X' + cos·sy·Y'
        // région en texels, à ramener en pixels Flash pour un clip exporté en haute résolution (Clip.res)
        float r = image.texelScale();
        float ox = image.x + region.offsetX / r;
        float oy = image.y + imageHeight(image, region) - region.offsetY / r;
        double rad = Math.toRadians(rotationDeg);
        float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
        // Matrice entité → monde Flash : [[cos·sx, -sin·sy], [sin·sx, cos·sy]]
        float e00 = cos * scaleX, e01 = -sin * scaleY, e10 = sin * scaleX, e11 = cos * scaleY;
        // Matrice clip → monde Flash = E · P
        float f00 = e00 * a + e01 * b, f01 = e00 * c + e01 * d, f02 = e00 * tx + e01 * ty;
        float f10 = e10 * a + e11 * b, f11 = e10 * c + e11 * d, f12 = e10 * tx + e11 * ty;
        // Région (u, v vers le haut) → clip : X = ox + u, Y = oy - v ; puis y gdx = H - y Flash
        affine.m00 = f00;
        affine.m01 = -f01;
        affine.m02 = x + f00 * ox + f01 * oy + f02;
        affine.m10 = -f10;
        affine.m11 = f11;
        affine.m12 = worldHeight - (y + f10 * ox + f11 * oy + f12);
        batch.draw(region, region.packedWidth / r, region.packedHeight / r, affine);
    }

    /**
     * Dessine la partie nommée {@code part} du symbole (SpriteLibrary.parts) à l'image {@code frame}, avec une
     * rotation propre en degrés ({@code partRotation}, NaN = celle du placement d'origine), comme body._rotation.
     */
    public boolean drawPart(SpriteBatch batch, String linkage, String part, int frame, float x, float y,
                            float scaleX, float scaleY, float partRotation, float worldHeight) {
        return drawPart(batch, linkage, part, frame, x, y, scaleX, scaleY, partRotation, 1, 1, Float.NaN, worldHeight);
    }

    /** Variante avec échelles propres de la partie (_xscale/_yscale) et position verticale imposée (_y, NaN = d'origine). */
    public boolean drawPart(SpriteBatch batch, String linkage, String part, int frame, float x, float y,
                            float scaleX, float scaleY, float partRotation, float partSx, float partSy, float partY,
                            float worldHeight) {
        String lib = libOf(linkage);
        if (lib == null || !ready(lib)) return false;
        SpriteLibrary l = libs.get(lib);
        SpriteLibrary.Placement p = l.parts.get(linkage + "/" + part);
        if (p == null) return false;
        SpriteLibrary.Clip image = l.clips.get(p.id);
        if (image == null) return false;
        TextureAtlas.AtlasRegion region = region(lib, p.id, Math.min(Math.max(frame, 1), image.frames) - 1);
        if (region == null) return false;
        float a = p.a, b = p.b, c = p.c, d = p.d;
        if (!Float.isNaN(partRotation)) {
            float sx = (float) Math.hypot(a, b), sy = (float) Math.hypot(c, d);
            double r = Math.toRadians(partRotation);
            float ca = (float) Math.cos(r), sa = (float) Math.sin(r);
            a = sx * ca; b = sx * sa; c = -sy * sa; d = sy * ca;
        }
        float res = image.texelScale();
        float ox = image.x + region.offsetX / res;
        float oy = image.y + imageHeight(image, region) - region.offsetY / res;
        a *= partSx; b *= partSx; c *= partSy; d *= partSy;
        float pty = Float.isNaN(partY) ? p.ty : partY;
        float f00 = scaleX * a, f01 = scaleX * c, f02 = scaleX * p.tx;
        float f10 = scaleY * b, f11 = scaleY * d, f12 = scaleY * pty;
        affine.m00 = f00;
        affine.m01 = -f01;
        affine.m02 = x + f00 * ox + f01 * oy + f02;
        affine.m10 = -f10;
        affine.m11 = f11;
        affine.m12 = worldHeight - (y + f10 * ox + f11 * oy + f12);
        if (p.alpha != null) { // _alpha de la partie à cette image
            if (p.alpha <= 0) return true;
            com.badlogic.gdx.graphics.Color before = batch.getColor().cpy();
            batch.setColor(before.r, before.g, before.b, before.a * p.alpha);
            batch.draw(region, region.packedWidth / res, region.packedHeight / res, affine);
            batch.setColor(before);
            return true;
        }
        batch.draw(region, region.packedWidth / res, region.packedHeight / res, affine);
        return true;
    }

    /** Image du clip {@code linkage} joué depuis {@code age} cycles (voir clipFrame). */
    public int playFrame(String linkage, long age) {
        String lib = libOf(linkage);
        if (lib == null) return 1;
        return clipFrame(libs.get(lib).symbol(linkage), age);
    }

    /** Clip exporté sous ce nom (boucles, arrêts, retrait), null s'il est inconnu ou pas encore chargé. */
    public SpriteLibrary.Clip symbolClip(String linkage) {
        String lib = libOf(linkage);
        return lib == null ? null : libs.get(lib).symbol(linkage);
    }

    /** Largeur (pixels Flash, dans le repère du parent) de la partie {@code part} : _width du clip placé ; 0 sans elle. */
    public float partWidth(String linkage, String part) {
        String lib = libOf(linkage);
        if (lib == null) return 0;
        SpriteLibrary.Placement p = libs.get(lib).parts.get(linkage + "/" + part);
        SpriteLibrary.Clip c = p == null ? null : libs.get(lib).clips.get(p.id);
        return c == null ? 0 : c.w * (float) Math.hypot(p.a, p.b);
    }

    /** Nombre d'images de la partie nommée, 0 si absente. */
    /** Rectangle {x0, y0, x1, y1} couvert par la partie {@code part} dans le repère de son clip, null si absente. */
    public float[] partRect(String linkage, String part) {
        String lib = libOf(linkage);
        if (lib == null) return null;
        SpriteLibrary.Placement p = libs.get(lib).parts.get(linkage + "/" + part);
        SpriteLibrary.Clip c = p == null ? null : libs.get(lib).clips.get(p.id);
        if (c == null) return null;
        float[] xs = {c.x, c.x + c.w, c.x, c.x + c.w}, ys = {c.y, c.y, c.y + c.h, c.y + c.h};
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            float X = p.a * xs[i] + p.c * ys[i] + p.tx, Y = p.b * xs[i] + p.d * ys[i] + p.ty;
            x0 = Math.min(x0, X);
            y0 = Math.min(y0, Y);
            x1 = Math.max(x1, X);
            y1 = Math.max(y1, Y);
        }
        return new float[]{x0, y0, x1, y1};
    }

    /** Position (_x, _y) et largeur de la partie {@code part} dans son clip, null si absente. */
    public float[] partBox(String linkage, String part) {
        String lib = libOf(linkage);
        if (lib == null) return null;
        SpriteLibrary.Placement p = libs.get(lib).parts.get(linkage + "/" + part);
        SpriteLibrary.Clip c = p == null ? null : libs.get(lib).clips.get(p.id);
        return c == null ? null : new float[]{p.tx, p.ty, c.w * (float) Math.hypot(p.a, p.b)};
    }

    public int partFrames(String linkage, String part) {
        String lib = libOf(linkage);
        if (lib == null) return 0;
        SpriteLibrary.Placement p = libs.get(lib).parts.get(linkage + "/" + part);
        SpriteLibrary.Clip c = p == null ? null : libs.get(lib).clips.get(p.id);
        return c == null ? 0 : loopFrames(c); // sans l'image de saut gotoAndPlay (corps de la boule de feu : 18 / 20)
    }

    /**
     * Rectangle englobant {x, y, largeur, hauteur} (repère Flash de l'entité, y vers le bas, échelle 1) de l'état
     * {@code animId} du clip : sert à centrer une image hors du jeu (icônes du frigo).
     *
     * @return false si le clip n'est pas disponible
     */
    /** Cadre {x, y, largeur, hauteur} du clip exporté (repère Flash du symbole, toutes images confondues). */
    public boolean clipRect(String linkage, float[] out) {
        String lib = libOf(linkage);
        if (lib == null) return false;
        SpriteLibrary.Clip c = libs.get(lib).clips.get(libs.get(lib).symbols.get(linkage));
        if (c == null) return false;
        out[0] = c.x;
        out[1] = c.y;
        out[2] = c.w;
        out[3] = c.h;
        return true;
    }

    public boolean bounds(String linkage, int animId, float[] out) {
        String lib = libOf(linkage);
        if (lib == null || !ready(lib)) return false;
        SpriteLibrary l = libs.get(lib);
        int symbolId = l.symbols.get(linkage);
        SpriteLibrary.Clip clip = l.clips.get(symbolId);
        // gotoAndStop au-delà de la dernière image : Flash reste sur la dernière (scie : un seul état)
        if (animId >= clip.subs.size() && !clip.subs.isEmpty()) animId = clip.subs.size() - 1;
        SpriteLibrary.Placement p = animId >= 0 && animId < clip.subs.size() ? clip.subs.get(animId) : null;
        // Même choix d'image que draw() avec subFrame = 1
        int imageId = p != null ? p.id : symbolId;
        SpriteLibrary.Clip image = l.clips.get(imageId);
        if (image == null) return false;
        int frame = p != null || clip.subs.isEmpty() || animId < 0 ? 1 : animId + 1;
        TextureAtlas.AtlasRegion region = region(lib, imageId, Math.min(Math.max(frame, 1), image.frames) - 1);
        if (region == null || region.packedWidth <= 0 || region.packedHeight <= 0) return false;
        float a = 1, b = 0, c = 0, d = 1, tx = 0, ty = 0;
        if (p != null) {
            a = p.a; b = p.b; c = p.c; d = p.d; tx = p.tx; ty = p.ty;
        }
        // Partie non vide de l'image (PNG recadré par l'atlas), dans le repère du clip (y vers le bas)
        float res = image.texelScale();
        float left = image.x + region.offsetX / res;
        float bottom = image.y + imageHeight(image, region) - region.offsetY / res;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            float X = left + ((i & 1) == 0 ? 0 : region.packedWidth / res);
            float Y = bottom - ((i & 2) == 0 ? 0 : region.packedHeight / res);
            float px = a * X + c * Y + tx, py = b * X + d * Y + ty;
            minX = Math.min(minX, px); maxX = Math.max(maxX, px);
            minY = Math.min(minY, py); maxY = Math.max(maxY, py);
        }
        out[0] = minX;
        out[1] = minY;
        out[2] = maxX - minX;
        out[3] = maxY - minY;
        return true;
    }

    private TextureAtlas.AtlasRegion region(String lib, int clipId, int index) {
        String key = lib + "/c" + clipId;
        TextureAtlas.AtlasRegion[] frames = regionCache.computeIfAbsent(key, k -> {
            com.badlogic.gdx.utils.Array<TextureAtlas.AtlasRegion> all = atlases.get(lib).findRegions("c" + clipId);
            TextureAtlas.AtlasRegion[] arr = new TextureAtlas.AtlasRegion[0];
            for (TextureAtlas.AtlasRegion r : all) {
                if (r.index >= arr.length) arr = java.util.Arrays.copyOf(arr, r.index + 1);
                arr[r.index] = r;
            }
            return arr;
        });
        return index >= 0 && index < frames.length ? frames[index] : null;
    }

    @Override
    public void dispose() {
        disposed = true;
        if (loader != null) {
            loader.shutdown();
            try { // décodage en cours : il s'arrête à la page suivante (disposed)
                loader.awaitTermination(2, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        for (java.util.concurrent.Future<Pending> f : loading.values()) { // pages déjà décodées : libérées
            if (f.isDone()) {
                try {
                    Pending p = f.get();
                    if (p != null) p.dispose();
                } catch (Exception ignored) {
                    // chargement échoué : rien à libérer
                }
            }
        }
        loading.clear();
        for (TextureAtlas a : atlases.values()) a.dispose();
        atlases.clear();
        if (tintShader != null) tintShader.dispose();
        if (blendShader != null) blendShader.dispose();
    }
}
