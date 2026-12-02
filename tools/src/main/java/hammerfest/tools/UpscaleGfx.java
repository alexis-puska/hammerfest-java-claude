package hammerfest.tools;

import hammerfest.data.HdImages;
import hammerfest.data.SpriteLibrary;
import hammerfest.json.Jsons;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Agrandit ×2 par IA (waifu2x-ncnn-vulkan, modèle cunet) les fonds et les dalles : dans le SWF, ce sont des bitmaps
 * JPEG à leur taille d'affichage, flous une fois la fenêtre à ×2 (les sprites vectoriels, eux, sont exportés à 200 %
 * par FFDec). Calcul sur le processeur ({@code -g -1}) : sur la carte graphique, Real-ESRGAN a fait planter le pilote
 * (Windows, erreur 0x116). Version 20220728 de waifu2x : celle de 2025 plante en mode processeur.
 *
 * <ul>
 *   <li>fonds : images du clip {@code hammer_bg} de l'export FFDec de gfx, recadrées sur leur partie visible
 *   (le haut du clip est transparent), dans {@code images/hd/bg/<image>.png} ;</li>
 *   <li>dalles et embouts : {@code images/tiles/*.png} (écrits par TileSkins) dans {@code images/hd/tiles/}, chaque
 *   dalle agrandie avec son embout collé à droite (plateforme de 20 cases, comme le jeu la dessine) puis redécoupée :
 *   seul, l'embout de 4 à 6 px n'a pas assez de contexte et l'IA lui donne des bords différents de la dalle ;</li>
 *   <li>images de l'interface dessinées par le niveau ({@link #UI_IMAGES} : colonnes de pierre, barre du bas) dans
 *   {@code images/hd/ui/} ;</li>
 *   <li>sprites de gfx et d'ending (arguments par groupes de 5) : export FFDec à 200 % ({@code <lib>-x2-ffdec},
 *   net pour les formes vectorielles) recopié dans {@code <lib>-x2}, sauf les clips qui contiennent un bitmap
 *   (décors : statues, portes, puits du premier niveau…), remplacés par leurs images à 100 % agrandies par waifu2x
 *   (gardées dans {@code <dossier de travail>/<lib>-ai} : pas recalculées tant que l'export à 100 % et le
 *   débruitage ne changent pas). PackSprites prend ensuite {@code <lib>-x2} (×2 partout, sauf
 *   {@link PackSprites#ONE_X}).</li>
 * </ul>
 * Index des cadres : {@code images/hd/hd.json} ({@link HdImages}).
 *
 * <p>Usage : UpscaleGfx &lt;export gfx&gt; &lt;sprites/gfx.json&gt; &lt;images/tiles&gt; &lt;images/hd&gt;
 * &lt;dossier waifu2x&gt; &lt;dossier de travail&gt; [&lt;export lib&gt; &lt;sprites/lib.json&gt; &lt;lib-frozen.xml&gt;
 * &lt;export lib ×2 FFDec&gt; &lt;lib-x2&gt;]…
 * Propriété {@code hammerfest.noise} : débruitage 0 à 3 (2).</p>
 */
public final class UpscaleGfx {

    static final String BG_SYMBOL = "hammer_bg";
    static final int SCALE = 2;
    /** Images de {@code images/} (bitmaps d'origine) agrandies dans {@code images/hd/ui/}. */
    static final String[] UI_IMAGES = {"colonnes", "bottomBar"};

    public static void main(String[] args) throws Exception {
        File gfx = new File(args[0]), gfxJson = new File(args[1]), tiles = new File(args[2]), out = new File(args[3]);
        File waifu = new File(args[4]), work = new File(args[5]);
        int noise = Integer.parseInt(System.getProperty("hammerfest.noise", "2"));

        SpriteLibrary lib = Jsons.read(new String(Files.readAllBytes(gfxJson.toPath()), StandardCharsets.UTF_8),
                SpriteLibrary.class);
        int id = lib.symbols.get(BG_SYMBOL);
        SpriteLibrary.Clip clip = lib.clips.get(id);
        File bgDir = clipDir(gfx, id);

        File bgIn = new File(work, "bg-in");
        File bgOut = new File(out, "bg"), tilesOut = new File(out, "tiles");
        File uiIn = new File(work, "ui-in"), uiOut = new File(out, "ui");
        clean(bgIn);
        clean(bgOut);
        clean(tilesOut);
        clean(uiIn);
        clean(uiOut);
        for (String n : UI_IMAGES) {
            File f = new File(tiles.getParentFile(), n + ".png");
            if (!f.isFile()) throw new IllegalStateException(f + " absent : lancer d'abord tools:copyAssets");
            Files.copy(f.toPath(), new File(uiIn, f.getName()).toPath());
        }

        HdImages index = new HdImages();
        index.res = SCALE;
        for (int n = 1; n <= clip.frames; n++) {
            File f = new File(bgDir, n + ".png");
            if (!f.isFile()) continue;
            BufferedImage img = ImageIO.read(f);
            int[] box = opaqueBox(img);
            if (box == null) continue;
            ImageIO.write(img.getSubimage(box[0], box[1], box[2], box[3]), "png", new File(bgIn, n + ".png"));
            HdImages.Rect r = new HdImages.Rect();
            r.x = clip.x + box[0];
            r.y = clip.y + box[1];
            r.w = box[2];
            r.h = box[3];
            index.backgrounds.put(n, r);
        }
        System.out.println("  " + index.backgrounds.size() + " fonds recadrés, agrandissement (débruitage " + noise + ")…");
        waifu2x(waifu, bgIn, bgOut, noise);
        System.out.println("  dalles et embouts…");
        File tilesIn = new File(work, "tiles-in"), tilesAi = new File(work, "tiles-ai");
        clean(tilesIn);
        clean(tilesAi);
        int joined = joinTiles(tiles, tilesIn);
        waifu2x(waifu, tilesIn, tilesAi, noise);
        check(tilesIn, tilesAi);
        splitTiles(tiles, tilesAi, tilesOut);
        System.out.println("  " + joined + " dalles agrandies avec leur embout");

        System.out.println("  colonnes et barre du bas…");
        waifu2x(waifu, uiIn, uiOut, noise);

        check(bgIn, bgOut);
        check(tiles, tilesOut);
        check(uiIn, uiOut);
        Files.write(new File(out, "hd.json").toPath(), Jsons.write(index).getBytes(StandardCharsets.UTF_8));
        System.out.println("  images agrandies dans " + out);

        for (int i = 6; i + 4 < args.length; i += 5) {
            File json = new File(args[i + 1]);
            String name = json.getName().replace(".json", "");
            SpriteLibrary l = Jsons.read(new String(Files.readAllBytes(json.toPath()), StandardCharsets.UTF_8), SpriteLibrary.class);
            sprites(name, new File(args[i]), new File(args[i + 2]), new File(args[i + 3]), new File(args[i + 4]), l,
                    waifu, new File(work, name + "-ai"), noise);
        }
    }

    /** Export ×2 d'une bibliothèque : celui de FFDec, avec les clips bitmap agrandis par waifu2x depuis l'export à 100 %. */
    static void sprites(String name, File export, File xml, File ffdec, File outX2, SpriteLibrary lib, File waifu,
                        File cache, int noise) throws IOException, InterruptedException {
        if (!ffdec.isDirectory()) {
            throw new IllegalStateException(ffdec + " absent : lancer d'abord ./export-gfx.sh (gfx) ou ./export-frozen.sh ending");
        }
        java.util.Set<Integer> bitmaps = bitmapClips(new String(Files.readAllBytes(xml.toPath()), StandardCharsets.UTF_8));
        bitmaps.retainAll(lib.clips.keySet());
        bitmaps.removeAll(PackSprites.ONE_X.getOrDefault(name, java.util.Set.of()));
        PackSprites.deleteRecursively(outX2);
        copyTree(ffdec.toPath(), outX2.toPath());
        System.out.println("  sprites de " + name + " : " + bitmaps.size() + " clips bitmap agrandis par waifu2x " + bitmaps);
        int computed = 0;
        for (int id : bitmaps) {
            File src = clipDir(export, id), ai = new File(cache, src.getName()), dst = new File(outX2, src.getName());
            if (!upToDate(src, ai, noise)) {
                clean(ai);
                waifu2x(waifu, src, ai, noise);
                check(src, ai);
                Files.write(new File(ai, NOISE_FILE).toPath(), String.valueOf(noise).getBytes(StandardCharsets.UTF_8));
                computed++;
            }
            clean(dst);
            File[] pngs = ai.listFiles((d, n) -> n.endsWith(".png"));
            if (pngs != null) for (File f : pngs) Files.copy(f.toPath(), new File(dst, f.getName()).toPath());
        }
        System.out.println("  export " + name + " ×2 dans " + outX2 + " (" + computed + " clips recalculés)");
    }

    /** Débruitage des images d'un dossier du cache. */
    static final String NOISE_FILE = "noise.txt";

    /** Images agrandies du cache encore valables : même débruitage, une par image d'origine, plus récentes qu'elle. */
    static boolean upToDate(File src, File ai, int noise) throws IOException {
        File n = new File(ai, NOISE_FILE);
        if (!n.isFile() || !new String(Files.readAllBytes(n.toPath()), StandardCharsets.UTF_8).trim().equals(String.valueOf(noise))) {
            return false;
        }
        File[] pngs = src.listFiles((d, name) -> name.endsWith(".png"));
        if (pngs == null) return false;
        for (File f : pngs) {
            File o = new File(ai, f.getName());
            if (!o.isFile() || o.lastModified() < f.lastModified()) return false;
        }
        File[] cached = ai.listFiles((d, name) -> name.endsWith(".png"));
        return cached != null && cached.length == pngs.length;
    }

    /**
     * Clips (DefineSprite) et formes de l'XML de FFDec qui contiennent, eux ou un de leurs enfants, un remplissage
     * bitmap (fillStyleType 64 à 67).
     */
    static java.util.Set<Integer> bitmapClips(String xml) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "<item type=\"(Define(?:Sprite|Shape\\d?|MorphShape\\d?)Tag)\"[^>]*?(?:spriteId|shapeId|characterId)=\"(\\d+)\"").matcher(xml);
        java.util.List<int[]> items = new ArrayList<>(); // {id, début, sprite ? 1 : 0}
        while (m.find()) items.add(new int[]{Integer.parseInt(m.group(2)), m.start(), m.group(1).startsWith("DefineSprite") ? 1 : 0});
        java.util.Map<Integer, String> body = new java.util.HashMap<>();
        java.util.Map<Integer, Boolean> sprite = new java.util.HashMap<>();
        for (int i = 0; i < items.size(); i++) {
            int[] it = items.get(i);
            int end = i + 1 < items.size() ? items.get(i + 1)[1] : xml.length();
            body.put(it[0], xml.substring(it[1], end));
            sprite.put(it[0], it[2] == 1);
        }
        java.util.Map<Integer, Boolean> memo = new java.util.HashMap<>();
        java.util.Set<Integer> out = new java.util.TreeSet<>();
        for (int id : body.keySet()) if (sprite.get(id) && hasBitmap(id, body, sprite, memo)) out.add(id);
        return out;
    }

    static boolean hasBitmap(int id, java.util.Map<Integer, String> body, java.util.Map<Integer, Boolean> sprite,
                             java.util.Map<Integer, Boolean> memo) {
        Boolean known = memo.get(id);
        if (known != null) return known;
        memo.put(id, false); // cycle éventuel
        String b = body.get(id);
        boolean r = false;
        if (b != null) {
            if (!sprite.get(id)) r = b.matches("(?s).*fillStyleType=\"(64|65|66|67)\".*");
            else {
                java.util.regex.Matcher c = java.util.regex.Pattern.compile("characterId=\"(\\d+)\"").matcher(b);
                while (!r && c.find()) {
                    int child = Integer.parseInt(c.group(1));
                    if (child != id) r = hasBitmap(child, body, sprite, memo);
                }
            }
        }
        memo.put(id, r);
        return r;
    }

    static void copyTree(java.nio.file.Path from, java.nio.file.Path to) throws IOException {
        try (java.util.stream.Stream<java.nio.file.Path> s = Files.walk(from)) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) s::iterator) {
                java.nio.file.Path d = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(d);
                else Files.copy(p, d, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /**
     * Dalle {@code tile_NN} et son embout {@code end_NN} côte à côte ({@code NN.png}) : la dalle entière puis l'embout,
     * comme une plateforme (LevelRenderer : le corps s'arrête où l'embout commence, 4 à 6 px avant le bout). Dalle sans
     * embout : seule. Renvoie le nombre d'assemblages.
     */
    static int joinTiles(File tiles, File out) throws IOException {
        int n = 0;
        File[] files = tiles.listFiles((d, name) -> name.startsWith("tile_") && name.endsWith(".png"));
        if (files == null) return 0;
        for (File t : files) {
            String nn = t.getName().substring("tile_".length());
            BufferedImage tile = ImageIO.read(t);
            File e = new File(tiles, "end_" + nn);
            BufferedImage end = e.isFile() ? ImageIO.read(e) : null;
            ImageIO.write(padEdges(tile, TILE_PAD), "png", new File(out, "t" + nn));
            if (end == null) continue;
            // embout : précédé des colonnes de la dalle qui le précèdent en jeu (plateforme de 2 cases : corps coupé à
            // 40 - 5 px), pas de la dernière colonne de l'image (un contour, qui laissait un liseré sur son bord gauche)
            int from = Math.max(0, END_CONTEXT_TO - END_CONTEXT), to = Math.min(tile.getWidth(), END_CONTEXT_TO);
            BufferedImage joined = new BufferedImage(to - from + end.getWidth(), Math.max(tile.getHeight(), end.getHeight()),
                    BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = joined.createGraphics();
            g.drawImage(tile.getSubimage(from, 0, to - from, tile.getHeight()), 0, 0, null);
            g.drawImage(end, to - from, 0, null);
            g.dispose();
            ImageIO.write(padEdges(joined, TILE_PAD), "png", new File(out, "e" + nn));
            n++;
        }
        return n;
    }

    /**
     * Marge autour des dalles assemblées, faite en prolongeant les pixels du bord : waifu2x traite mal les bords de
     * l'image (l'embout, collé au bord droit, perdait son biseau et sortait en escalier) ; une marge transparente
     * rendait, elle, les bords haut et bas semi-transparents.
     */
    static final int TILE_PAD = 8;
    /** Colonnes de la dalle collées devant l'embout pour l'agrandir : de 15 à 34 (fin du corps d'une plateforme de 2 cases). */
    static final int END_CONTEXT = 20, END_CONTEXT_TO = 35;

    static BufferedImage padEdges(BufferedImage img, int pad) {
        int w = img.getWidth(), h = img.getHeight();
        BufferedImage o = new BufferedImage(w + 2 * pad, h + 2 * pad, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < o.getHeight(); y++) {
            for (int x = 0; x < o.getWidth(); x++) {
                o.setRGB(x, y, img.getRGB(Math.max(0, Math.min(w - 1, x - pad)), Math.max(0, Math.min(h - 1, y - pad))));
            }
        }
        return o;
    }

    /** Redécoupe les assemblages agrandis ({@link #joinTiles}) en {@code tile_NN.png} et {@code end_NN.png}. */
    static void splitTiles(File tiles, File ai, File out) throws IOException {
        File[] files = tiles.listFiles((d, name) -> name.startsWith("tile_") && name.endsWith(".png"));
        if (files == null) return;
        for (File t : files) {
            String nn = t.getName().substring("tile_".length());
            BufferedImage tile = ImageIO.read(t), big = ImageIO.read(new File(ai, "t" + nn));
            int tw = tile.getWidth() * SCALE, th = tile.getHeight() * SCALE, p = TILE_PAD * SCALE;
            ImageIO.write(copy(big, p, p, tw, th), "png", new File(out, t.getName()));
            File e = new File(tiles, "end_" + nn);
            if (e.isFile()) {
                BufferedImage end = ImageIO.read(e), joined = ImageIO.read(new File(ai, "e" + nn));
                int ctx = Math.min(tile.getWidth(), END_CONTEXT_TO) - Math.max(0, END_CONTEXT_TO - END_CONTEXT);
                ImageIO.write(copy(joined, p + ctx * SCALE, p, end.getWidth() * SCALE, end.getHeight() * SCALE), "png",
                        new File(out, e.getName()));
            }
        }
    }

    static BufferedImage copy(BufferedImage src, int x, int y, int w, int h) {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = o.createGraphics();
        g.drawImage(src.getSubimage(x, y, w, h), 0, 0, null);
        g.dispose();
        return o;
    }

    /** Dossier de l'export FFDec du clip : DefineSprite_&lt;id&gt; ou DefineSprite_&lt;id&gt;_&lt;nom&gt;. */
    static File clipDir(File export, int id) {
        File[] dirs = export.listFiles((d, name) -> name.equals("DefineSprite_" + id) || name.startsWith("DefineSprite_" + id + "_"));
        if (dirs == null || dirs.length == 0) throw new IllegalStateException("clip " + id + " absent de " + export);
        return dirs[0];
    }

    /** {x, y, w, h} des pixels non transparents, ou null si l'image est vide. */
    static int[] opaqueBox(BufferedImage img) {
        int x0 = img.getWidth(), y0 = img.getHeight(), x1 = -1, y1 = -1;
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++)
                if ((img.getRGB(x, y) >>> 24) != 0) {
                    x0 = Math.min(x0, x);
                    y0 = Math.min(y0, y);
                    x1 = Math.max(x1, x);
                    y1 = Math.max(y1, y);
                }
        return x1 < 0 ? null : new int[]{x0, y0, x1 - x0 + 1, y1 - y0 + 1};
    }

    /**
     * waifu2x sur un dossier, sur le processeur. Les grandes images sont traitées d'un seul bloc ({@code -t 1000}) :
     * en mode processeur, le découpage en blocs fait planter cette version.
     */
    static void waifu2x(File dir, File in, File out, int noise) throws IOException, InterruptedException {
        File exe = new File(dir, "waifu2x-ncnn-vulkan.exe");
        if (!exe.isFile()) throw new IllegalStateException(exe + " absent : voir PLAN.md (« Fonds et dalles ×2 »)");
        List<String> cmd = new ArrayList<>(List.of(exe.getAbsolutePath(), "-g", "-1",
                "-m", new File(dir, "models-cunet").getAbsolutePath(), "-n", String.valueOf(noise),
                "-s", String.valueOf(SCALE), "-t", "1000", "-f", "png",
                "-i", in.getAbsolutePath(), "-o", out.getAbsolutePath()));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        int code = p.waitFor();
        if (code != 0) throw new IllegalStateException("waifu2x : code de sortie " + code + " (" + in + ")");
    }

    /** Chaque PNG d'entrée a son image agrandie, au double de sa taille. */
    static void check(File in, File out) throws IOException {
        File[] files = in.listFiles((d, name) -> name.endsWith(".png"));
        if (files == null) return;
        for (File f : files) {
            File o = new File(out, f.getName());
            if (!o.isFile()) throw new IllegalStateException(o + " absent après waifu2x");
            BufferedImage a = ImageIO.read(f), b = ImageIO.read(o);
            if (b.getWidth() != a.getWidth() * SCALE || b.getHeight() != a.getHeight() * SCALE)
                throw new IllegalStateException(o + " : " + b.getWidth() + "×" + b.getHeight() + " au lieu du double de "
                        + a.getWidth() + "×" + a.getHeight());
        }
    }

    static void clean(File dir) throws IOException {
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) if (f.isFile()) Files.delete(f.toPath());
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("impossible de créer " + dir);
    }

    private UpscaleGfx() {
    }
}
