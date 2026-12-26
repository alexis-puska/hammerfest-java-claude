package hammerfest.tools;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.tools.texturepacker.TexturePacker;
import hammerfest.data.SpriteLibrary;
import hammerfest.json.Jsons;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;

/**
 * Assemble en atlas libGDX les images utiles d'une bibliothèque de sprites :
 * les sous-clips "sub" (animations) et les clips sans sous-clip. Région {@code c<id>},
 * index = n° d'image - 1.
 *
 * <p>Usage : {@code PackSprites <lib.json> <dossier PNG FFDec> <dossier assets/sprites> <nom>}</p>
 */
public final class PackSprites {

    public static void main(String[] args) throws Exception {
        if (args.length != 4) {
            System.err.println("Usage: PackSprites <lib.json> <pngDir> <outDir> <name>");
            System.exit(2);
        }
        SpriteLibrary lib = Jsons.read(new String(Files.readAllBytes(new File(args[0]).toPath()),
                StandardCharsets.UTF_8), SpriteLibrary.class);
        File pngDir = new File(args[1]);
        File outDir = new File(args[2]);
        String name = args[3];

        Set<Integer> needed = new HashSet<>();
        for (var e : lib.clips.entrySet()) {
            // Le clip lui-même est nécessaire dès qu'une de ses images n'a pas de sous-clip "sub"
            // (ex. objets : la plupart des images sont dessinées directement dans le clip).
            boolean missingSub = e.getValue().subs.isEmpty();
            for (SpriteLibrary.Placement p : e.getValue().subs) {
                if (p != null) needed.add(p.id);
                else missingSub = true;
            }
            if (missingSub) needed.add(e.getKey());
            if (OWN_IMAGE.getOrDefault(name, Set.of()).contains(e.getKey())) {
                needed.add(e.getKey());
                e.getValue().ownImage = true;
            }
            if (e.getValue().layers != null) {
                for (java.util.List<SpriteLibrary.Placement> l : e.getValue().layers) if (l != null) for (SpriteLibrary.Placement p : l) needed.add(p.id);
            }
        }

        File staging = new File(pngDir.getParentFile(), name + "-staging");
        deleteRecursively(staging);
        staging.mkdirs();
        File[] dirs = pngDir.listFiles(File::isDirectory);
        // Export entier zoomé (export-x2.sh : <lib>-x2, propriété hammerfest.libRes) : texels par pixel Flash de
        // toutes les images ; les découpes en pixels (cutInner, cutLayers) en tiennent compte.
        float libRes = Float.parseFloat(System.getProperty("hammerfest.libRes", "1"));
        if (libRes != 1f) {
            for (SpriteLibrary.Clip c : lib.clips.values()) c.res = libRes;
            System.out.println("  images à " + libRes + " texels par pixel (" + pngDir.getName() + ")");
        }
        // Clips exportés en haute résolution (tools/sprites-hd.txt, export-hd.sh) : images de <lib>-hd
        java.util.Map<Integer, Float> hd = HdSprites.read(name);
        File hdDir = new File(pngDir.getParentFile(), name + "-hd");
        File[] hdDirs = hdDir.listFiles(File::isDirectory);
        HD_DIRS.clear();
        for (var e : hd.entrySet()) {
            int id = e.getKey();
            SpriteLibrary.Clip c = lib.clips.get(id);
            if (c == null) throw new IllegalStateException(name + " : clip HD " + id + " absent de la bibliothèque");
            if (c.layers != null || CUT_INNER.containsKey(name + "/" + id) || OVERLAY_GLOW.getOrDefault(name, Set.of()).contains(id)) {
                throw new IllegalStateException(name + " : clip HD " + id + " avec couches, découpe ou lueur (traitements en pixels ×1)");
            }
            if (hdDirs == null || !new File(hdDir, dirName(hdDirs, id)).isDirectory()) {
                throw new IllegalStateException(name + " : images HD du clip " + id + " absentes de " + hdDir
                        + " : lancer d'abord ./export-hd.sh");
            }
            c.res = e.getValue();
            HD_DIRS.put(id, new File(hdDir, dirName(hdDirs, id)));
        }
        int copied = 0;
        // clips faits d'une seule forme (bouton posé avec un mode de fusion : éclair de hammer_fx_death) : dessinés ici
        SHAPE_IMAGES.clear();
        for (var e : lib.clips.entrySet()) {
            if (e.getValue().shapeId == null) continue;
            java.awt.image.BufferedImage im = renderShape(new File(pngDir.getParentFile(), name + ".xml"), e.getValue());
            SHAPE_IMAGES.put(e.getKey(), im);
            javax.imageio.ImageIO.write(im, "png", new File(staging, "c" + e.getKey() + "_0.png"));
            copied++;
            System.out.println("  clip " + e.getKey() + " : forme " + e.getValue().shapeId + " dessinée (" + im.getWidth() + "x" + im.getHeight() + ")");
        }
        if (dirs != null) {
            for (File d : dirs) {
                String[] parts = d.getName().split("_");
                if (parts.length < 2 || !parts[0].equals("DefineSprite")) continue;
                int id = Integer.parseInt(parts[1]);
                if (!needed.contains(id)) continue;
                if (hd.containsKey(id)) d = new File(hdDir, dirName(hdDirs, id));
                else if (libRes != 1f && (tooBig(d) || ONE_X.getOrDefault(name, Set.of()).contains(id))) d = oneX(lib, name, pngDir, d, id);
                File[] frames = d.listFiles((dd, n) -> n.endsWith(".png"));
                if (frames == null) continue;
                for (File f : frames) {
                    int frame = Integer.parseInt(f.getName().replace(".png", ""));
                    File dest = new File(staging, "c" + id + "_" + (frame - 1) + ".png");
                    int[] cut = CUT_INNER.get(name + "/" + id);
                    SpriteLibrary.Clip owner = lib.clips.get(id);
                    if (owner != null && owner.blankFrames != null && owner.blankFrames.contains(frame)) {
                        continue; // image entièrement dessinée par ses couches teintées (rayons d'arme) : pas de région
                    }
                    java.util.List<SpriteLibrary.Placement> layerList = owner != null && owner.layers != null
                            && frame - 1 < owner.layers.size() ? owner.layers.get(frame - 1) : null;
                    if (layerList != null) { // couches à la demande (balle de la fraise) ou teintées : pas à découper
                        layerList = layerList.stream().filter(p -> p.part == null && p.tintRgb == null).collect(java.util.stream.Collectors.toList());
                        if (layerList.isEmpty()) layerList = null;
                    }
                    if (layerList != null || cut != null) {
                        File src = f;
                        if (cut != null) { // lame de la scie, puis couches animées éventuelles
                            cutInner(f, new File(new File(pngDir, dirName(dirs, cut[0])), "1.png"), lib, id, cut[0], dest);
                            src = dest;
                        }
                        if (layerList != null) cutLayers(src, pngDir, dirs, lib, id, frame, layerList, dest);
                    } else if (OVERLAY_GLOW.getOrDefault(name, Set.of()).contains(id)) {
                        removeOverlayGlow(f, dest);
                    } else if (OVERLAY_DARKEN.getOrDefault(name, Set.of()).contains(id)) {
                        softenOverlayBlack(f, dest);
                    } else if (!padToCanvas(f, dest, owner, frame, id)) {
                        Files.copy(f.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                    copied++;
                }
            }
        }
        System.out.println("  " + copied + " images (" + needed.size() + " clips) à assembler");

        TexturePacker.Settings s = new TexturePacker.Settings();
        s.maxWidth = 2048;
        s.maxHeight = 2048;
        s.paddingX = 2;
        s.paddingY = 2;
        s.duplicatePadding = true;
        s.edgePadding = true;
        s.stripWhitespaceX = true;
        s.stripWhitespaceY = true;
        s.filterMin = Texture.TextureFilter.Linear;
        s.filterMag = Texture.TextureFilter.Linear;
        s.combineSubdirectories = false;
        s.useIndexes = true;
        s.silent = true;
        outDir.mkdirs();
        for (File old : outDir.listFiles((d, n) -> n.startsWith(name) && (n.endsWith(".png") || n.endsWith(".atlas")))) {
            old.delete();
        }
        TexturePacker.process(s, staging.getAbsolutePath(), outDir.getAbsolutePath(), name);
        deleteRecursively(staging);
        System.out.println("  atlas écrit : " + new File(outDir, name + ".atlas"));
        boolean covered = false; // marques de layoutSprites (cutLayers), retirées de la bibliothèque
        for (SpriteLibrary.Clip c : lib.clips.values()) {
            if (c.layers == null) continue;
            for (java.util.List<SpriteLibrary.Placement> l : c.layers) {
                if (l == null) continue;
                for (SpriteLibrary.Placement p : l) {
                    covered |= p.covered != null;
                    p.covered = null;
                }
            }
        }
        if (hiddenLayers > 0) System.out.println("  " + hiddenLayers + " couches cachées sous une partie fixe, laissées dans l'image");
        if (covered || !hd.isEmpty() || libRes != 1f || OWN_IMAGE.containsKey(name)) { // résolution des régions, ownImage : notés dans la bibliothèque, en même temps que l'atlas
            Files.write(new File(args[0]).toPath(), Jsons.write(lib).getBytes(StandardCharsets.UTF_8));
            System.out.println("  clips haute résolution : " + hd + " -> " + args[0]);
        }
    }

    /**
     * Clips contenant un halo en mode de fusion « overlay » que FFDec rend en disque noir : torche (73) et sa
     * flamme (72), halo = clip 66 (cercles blancs à 10, 15 et 30 %). Le jeu dessine ce halo lui-même.
     */
    static final java.util.Map<String, Set<Integer>> OVERLAY_GLOW = java.util.Map.of("gfx", Set.of(72, 73));

    /**
     * Clips dont un disque noir est en mode « overlay » (FFDec le rend opaque) : halo de la lettre CRISTAL qui
     * s'allume (hammer_fx_letter_pop, 218, cercle 206). Sur le bandeau clair (≈ 75 %), l'overlay du noir donne 2 × 0,75 - 1
     * = 50 % : assombrit d'un tiers environ, approché en gardant un tiers de l'opacité des pixels noirs.
     */
    static final java.util.Map<String, Set<Integer>> OVERLAY_DARKEN = java.util.Map.of("gfx", Set.of(218));

    static void softenOverlayBlack(File src, File dest) throws java.io.IOException {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(src);
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int argb = img.getRGB(x, y);
                if ((argb & 0xffffff) == 0 && (argb >>> 24) > 0) img.setRGB(x, y, Math.round((argb >>> 24) / 3f) << 24);
            }
        }
        javax.imageio.ImageIO.write(img, "png", dest);
    }

    /**
     * Clips gardés à 100 % dans un export zoomé (images de l'export sans « -x2 », voir {@link #oneX}) : le ×2 n'y
     * gagne rien et quadruple leur place. gfx : fonds hammer_bg (764, bitmaps remplacés par images/hd, voir
     * UpscaleGfx), voile d'obscurité hammer_fx_darkness (306, dégradé flou) et masques de transition modeMaskOut (3)
     * et modeMaskIn (370, aplats).
     */
    /**
     * Clips dont l'image, et pas seulement le sous-clip « sub », est dessinée ({@code Clip.ownImage}) : gfx 340
     * tuberculab, laboratoire de la fin du jeu (mur, lampe, bibliothèque) autour de sa porte d'ascenseur animée (339,
     * boîte opaque sur ses 289 images, qui recouvre celle de l'image fixe).
     */
    static final java.util.Map<String, Set<Integer>> OWN_IMAGE = java.util.Map.of("gfx", Set.of(340));

    static final java.util.Map<String, Set<Integer>> ONE_X = java.util.Map.of("gfx", Set.of(764, 306, 3, 370),
            // boules de extendSequence : figées dans l'export ×2 (stop() en image 1), leurs 110 images d'origine à 100 %
            "anims", Set.of(2783));

    /**
     * Image d'un clip rognée seule par FFDec à son propre dessin (image 1 des boules de extendSequence : 173 x 23 au lieu de
     * 495 x 435) : replacée dans le cadre commun du clip d'après le cadre vectoriel de l'image (Clip.box) ; false si
     * l'image a déjà la taille du clip (copie simple).
     */
    static boolean padToCanvas(File src, File dest, SpriteLibrary.Clip c, int frame, int id) throws java.io.IOException {
        if (c == null || c.box == null || frame < 1 || frame * 4 > c.box.length) return false;
        float k = c.texelScale();
        int w = Math.round(c.w * k), h = Math.round(c.h * k);
        java.awt.image.BufferedImage img;
        try (javax.imageio.stream.ImageInputStream in = javax.imageio.ImageIO.createImageInputStream(src)) {
            java.util.Iterator<javax.imageio.ImageReader> it = javax.imageio.ImageIO.getImageReaders(in);
            if (!it.hasNext()) return false;
            javax.imageio.ImageReader r = it.next();
            r.setInput(in);
            int iw = r.getWidth(0), ih = r.getHeight(0);
            r.dispose();
            if (Math.abs(iw - w) <= 2 && Math.abs(ih - h) <= 2) return false;
        }
        float x0 = c.box[(frame - 1) * 4], y0 = c.box[(frame - 1) * 4 + 1];
        if (x0 == 0 && y0 == 0 && c.box[(frame - 1) * 4 + 2] == 0) return false; // image vide
        img = javax.imageio.ImageIO.read(src);
        if (img.getWidth() > w || img.getHeight() > h) return false; // plus grande que le cadre : pas un simple rognage
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        int ox = Math.max(0, Math.min(w - img.getWidth(), Math.round((x0 - c.x) * k)));
        int oy = Math.max(0, Math.min(h - img.getHeight(), Math.round((y0 - c.y) * k)));
        java.awt.Graphics2D g = out.createGraphics();
        g.drawImage(img, ox, oy, null);
        g.dispose();
        javax.imageio.ImageIO.write(out, "png", dest);
        System.out.println("  clip " + id + " image " + frame + " : " + img.getWidth() + "x" + img.getHeight()
                + " replacée dans " + w + "x" + h + " en (" + ox + ", " + oy + ")");
        return true;
    }

    /** Retire le halo noir : pixels noirs purs peu opaques (au plus 31 %) rendus transparents. */
    static void removeOverlayGlow(File src, File dest) throws java.io.IOException {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(src);
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(img.getWidth(), img.getHeight(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int argb = img.getRGB(x, y);
                int a = argb >>> 24;
                boolean glow = (argb & 0xffffff) == 0 && a > 0 && a <= 80;
                out.setRGB(x, y, glow ? 0 : argb);
            }
        }
        javax.imageio.ImageIO.write(out, "png", dest);
    }

    /**
     * Sous-clips tournés par le jeu sous d'autres couches (lame de la scie : 268 dans 279, sub.sub._rotation) :
     * « lib/clip » → {sous-clip}. Leurs pixels sont retirés de l'image du clip, le jeu dessine le sous-clip tourné.
     */
    static final java.util.Map<String, int[]> CUT_INNER = java.util.Map.of("anims/279", new int[]{268});

    /** Côté maximal d'une image dans une page d'atlas (2048 moins les marges du TexturePacker). */
    static final int MAX_IMAGE_SIZE = 2040;

    /**
     * Part des pixels d'une couche recouverte (Placement.covered) encore visibles dans l'image figée en dessous de
     * laquelle elle est jugée cachée par la partie fixe du dessus (cutLayers).
     */
    static final double HIDDEN_LAYER = 0.15;
    /** Couches cachées retirées pendant l'assemblage en cours (cutLayers). */
    static int hiddenLayers;

    /** Les images de ce clip dépassent-elles une page d'atlas ? (lit seulement l'en-tête de la première) */
    static boolean tooBig(File clipDir) throws java.io.IOException {
        File[] pngs = clipDir.listFiles((dd, n) -> n.endsWith(".png"));
        if (pngs == null || pngs.length == 0) return false;
        try (javax.imageio.stream.ImageInputStream in = javax.imageio.ImageIO.createImageInputStream(pngs[0])) {
            java.util.Iterator<javax.imageio.ImageReader> readers = javax.imageio.ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return false;
            javax.imageio.ImageReader r = readers.next();
            try {
                r.setInput(in);
                return r.getWidth(0) > MAX_IMAGE_SIZE || r.getHeight(0) > MAX_IMAGE_SIZE;
            } finally {
                r.dispose();
            }
        }
    }

    /**
     * Clip trop grand une fois zoomé (bande de nuages hammer_fx_clouds : 2522 px à ×2), ou de {@link #ONE_X} : images de l'export à 100 %
     * (dossier sans « -x2 ») et {@code res} remis à 1 pour ce clip. Refusé pour une couche ou une découpe, dont les
     * pixels sont croisés avec ceux d'autres clips à la résolution de l'export.
     */
    static File oneX(SpriteLibrary lib, String name, File pngDir, File clipDir, int id) {
        for (SpriteLibrary.Clip c : lib.clips.values()) {
            if (c.layers == null) continue;
            for (java.util.List<SpriteLibrary.Placement> l : c.layers) {
                if (l != null) for (SpriteLibrary.Placement p : l) {
                    if (p.id == id) throw new IllegalStateException(name + " : couche " + id + " trop grande pour l'atlas à ×" + c.res);
                }
            }
        }
        for (var e : CUT_INNER.entrySet()) {
            boolean inner = false;
            for (int i : e.getValue()) inner |= i == id;
            if (inner || e.getKey().equals(name + "/" + id)) {
                throw new IllegalStateException(name + " : clip découpé " + id + " trop grand pour l'atlas zoomé");
            }
        }
        File one = new File(new File(pngDir.getParentFile(), pngDir.getName().replaceFirst("-x2$", "")), clipDir.getName());
        if (!one.isDirectory()) throw new IllegalStateException(name + " : clip " + id + " trop grand et " + one + " absent");
        SpriteLibrary.Clip c = lib.clips.get(id);
        if (c != null) c.res = null;
        System.out.println("  clip " + id + " gardé à 100 % (" + one + ")");
        return one;
    }

    /** Images des clips faits d'une seule forme (Clip.shapeId), dessinées pour l'assemblage en cours. */
    static final java.util.Map<Integer, java.awt.image.BufferedImage> SHAPE_IMAGES = new java.util.HashMap<>();

    /** Dossier des images HD (export-hd.sh) des clips de la table sprites-hd.txt : couches lues à leur résolution. */
    static final java.util.Map<Integer, File> HD_DIRS = new java.util.HashMap<>();

    /**
     * Dessine la forme {@code c.shapeId} de l'XML FFDec {@code xml} par la matrice de son enregistrement, dans le cadre du
     * clip (c.x, c.y, c.w, c.h) à c.texelScale() texels par pixel (ShapeRaster : remplissages unis et dégradés).
     */
    static java.awt.image.BufferedImage renderShape(File xml, SpriteLibrary.Clip c) throws Exception {
        org.w3c.dom.Element shape = shapeElement(xml, c.shapeId);
        if (shape == null) throw new IllegalStateException("forme " + c.shapeId + " absente de " + xml);
        float k = c.texelScale();
        int w = Math.max(1, (int) Math.ceil(c.w * k)), h = Math.max(1, (int) Math.ceil(c.h * k));
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.scale(k, k);
        g.translate(-c.x, -c.y);
        g.scale(1 / 20.0, 1 / 20.0);
        float[] m = c.shapeMatrix;
        if (m != null) g.transform(new java.awt.geom.AffineTransform(m[0], m[1], m[2], m[3], m[4], m[5]));
        new ShapeRaster(shape).draw(g);
        g.dispose();
        return img;
    }

    /** Élément {@code <item type="DefineShape…" shapeId="id">} de l'XML FFDec, lu sans charger tout le document. */
    static org.w3c.dom.Element shapeElement(File xml, int id) throws Exception {
        StringBuilder sb = null;
        String indent = null;
        try (java.io.BufferedReader r = Files.newBufferedReader(xml.toPath(), StandardCharsets.UTF_8)) {
            for (String line; (line = r.readLine()) != null; ) {
                if (sb == null) {
                    if (line.contains("type=\"DefineShape") && line.contains("shapeId=\"" + id + "\"")) {
                        sb = new StringBuilder(line).append(System.lineSeparator());
                        indent = line.substring(0, line.indexOf('<'));
                    }
                } else {
                    sb.append(line).append(System.lineSeparator());
                    if (line.startsWith(indent + "</item>")) break;
                }
            }
        }
        if (sb == null) return null;
        javax.xml.parsers.DocumentBuilder b = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder();
        return b.parse(new org.xml.sax.InputSource(new java.io.StringReader(sb.toString()))).getDocumentElement();
    }

    static String dirName(File[] dirs, int id) {
        for (File d : dirs) {
            String[] parts = d.getName().split("_");
            if (parts.length >= 2 && parts[0].equals("DefineSprite") && parts[1].equals(String.valueOf(id))) return d.getName();
        }
        return "DefineSprite_" + id;
    }

    /** Retire de l'image du clip les pixels identiques à ceux du sous-clip (là où aucune couche ne le recouvre). */
    static void cutInner(File src, File innerPng, SpriteLibrary lib, int outerId, int innerId, File dest) throws java.io.IOException {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(src), in = javax.imageio.ImageIO.read(innerPng);
        SpriteLibrary.Clip o = lib.clips.get(outerId), c = lib.clips.get(innerId);
        SpriteLibrary.Placement p = o.subs.isEmpty() ? null : o.subs.get(0);
        float res = o.texelScale(); // décalage en pixels Flash → texels de l'export
        int ox = Math.round((c.x + (p == null ? 0 : p.tx) - o.x) * res), oy = Math.round((c.y + (p == null ? 0 : p.ty) - o.y) * res);
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(img.getWidth(), img.getHeight(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        int cut = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int v = img.getRGB(x, y), ix = x - ox, iy = y - oy;
                if (ix >= 0 && iy >= 0 && ix < in.getWidth() && iy < in.getHeight()) {
                    int w = in.getRGB(ix, iy);
                    // bord anticrénelé de la lame : couleurs mêlées au fond, tolérance plus large
                    if ((w >>> 24) > 0 && close(v, w, (w >>> 24) < 250 || (v >>> 24) < 250 ? 80 : 28)) {
                        v = 0;
                        cut++;
                    }
                }
                out.setRGB(x, y, v);
            }
        }
        javax.imageio.ImageIO.write(out, "png", dest);
        System.out.println("  clip " + outerId + " : " + cut + " pixels du sous-clip " + innerId + " retirés");
    }

    /**
     * Retire de l'image d'un clip les pixels de ses couches animées (SpriteLibrary.Clip.layers) : pour chaque couche,
     * l'image de la couche qui correspond le mieux (le clip a pu être placé à n'importe quelle image) est projetée par
     * sa matrice et les pixels identiques sont effacés ; le jeu redessine la couche à son image courante.
     */
    static void cutLayers(File src, File pngDir, File[] dirs, SpriteLibrary lib, int ownerId, int frame,
                          java.util.List<SpriteLibrary.Placement> layers, File dest) throws java.io.IOException {
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(src);
        SpriteLibrary.Clip o = lib.clips.get(ownerId);
        boolean[][] erase = new boolean[img.getHeight()][img.getWidth()];
        // objets : la couche recouvre une partie fixe simple (ombre, socle) → toute sa surface est effacée ;
        // ennemis : seulement ses pixels visibles, pour ne pas trouer le corps sous les ailes ou les étoiles
        Integer score = lib.symbols.get("hammer_item_score"), special = lib.symbols.get("hammer_item_special");
        // (une seule couche : remplissage animé sur un contour fixe, hippo-flocon, arc-en-miel ; plusieurs petites couches
        // posées sur le corps, comme les éclats de la brioche dorée : découpe par couleur, sinon le corps serait troué)
        boolean fullErase = layers.size() == 1 && layers.get(0).blend == null
                && (Integer.valueOf(ownerId).equals(score) || Integer.valueOf(ownerId).equals(special));
        for (SpriteLibrary.Placement p : layers) {
            SpriteLibrary.Clip c = lib.clips.get(p.id);
            if (c == null) continue;
            // couche exportée en HD : ses images HD, à la résolution de Clip.res (texelScale)
            File dir = HD_DIRS.getOrDefault(p.id, new File(pngDir, dirName(dirs, p.id)));
            boolean[][] best = null;
            int bestCount = 0, maxTotal = 0;
            for (int fr = 1; fr <= c.frames; fr++) {
                File png = new File(dir, fr + ".png");
                java.awt.image.BufferedImage in = SHAPE_IMAGES.get(p.id); // forme dessinée ici, sinon image exportée
                if (in == null) {
                    if (!png.exists()) continue;
                    in = javax.imageio.ImageIO.read(png);
                }
                boolean[][] mask = new boolean[img.getHeight()][img.getWidth()];
                int count = 0, total = 0;
                double det = p.a * p.d - p.b * p.c;
                if (Math.abs(det) < 1e-6) continue;
                // texels de l'image → pixels Flash du clip → pixels Flash de la couche → texels de la couche
                double res = o.texelScale(), layerRes = c.texelScale();
                for (int y = 0; y < img.getHeight(); y++) {
                    for (int x = 0; x < img.getWidth(); x++) {
                        double X = o.x + (x + 0.5) / res - p.tx, Y = o.y + (y + 0.5) / res - p.ty;
                        double cx = (p.d * X - p.c * Y) / det, cy = (-p.b * X + p.a * Y) / det;
                        int ix = (int) Math.floor((cx - c.x) * layerRes), iy = (int) Math.floor((cy - c.y) * layerRes);
                        if (ix < 0 || iy < 0 || ix >= in.getWidth() || iy >= in.getHeight()) continue;
                        int w = in.getRGB(ix, iy), v = img.getRGB(x, y);
                        if ((w >>> 24) == 0) continue;
                        total++;
                        boolean same = close(v, w, (w >>> 24) < 250 || (v >>> 24) < 250 ? 80 : 36);
                        if (p.blend != null) {
                            // élément à mode de fusion : FFDec le rend sombre (superposition d'un blanc sur fond
                            // transparent : noir) ; on efface les pixels sombres de son emprise, et pour l'addition
                            // aussi ceux qui lui ressemblent (rendu normal). Les parties claires d'autres éléments posés
                            // au-dessus (points blancs de l'éclair) restent.
                            boolean dark = (v >>> 24) > 0 && Math.max((v >> 16) & 0xff, Math.max((v >> 8) & 0xff, v & 0xff)) < 70;
                            same = p.blend == 13 ? dark : same || dark;
                        }
                        if (same) count++;
                        if (same || (fullErase && !p.under)) mask[y][x] = true;
                    }
                }
                maxTotal = Math.max(maxTotal, total);
                if (count > bestCount) {
                    bestCount = count;
                    best = mask;
                }
            }
            if (Boolean.TRUE.equals(p.covered) && p.blend == null && bestCount < HIDDEN_LAYER * maxTotal) {
                // cachée sous une partie fixe dessinée au-dessus (plante dans le tuyau de Mario, décor arrêté) : elle
                // reste dans l'image telle quelle et n'est pas redessinée, sinon elle passerait devant
                o.layers.get(frame - 1).remove(p);
                hiddenLayers++;
                continue;
            }
            if (best != null) {
                for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) erase[y][x] |= best[y][x];
            }
        }
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(img.getWidth(), img.getHeight(),
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) out.setRGB(x, y, erase[y][x] ? 0 : img.getRGB(x, y));
        javax.imageio.ImageIO.write(out, "png", dest);
    }

    static boolean close(int v, int w, int tol) {
        for (int sh = 0; sh <= 24; sh += 8) if (Math.abs(((v >>> sh) & 0xff) - ((w >>> sh) & 0xff)) > tol) return false;
        return true;
    }

    static void deleteRecursively(File f) {
        if (!f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteRecursively(c);
        f.delete();
    }

    private PackSprites() {
    }
}
