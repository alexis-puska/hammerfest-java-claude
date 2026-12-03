package hammerfest.tools;

import hammerfest.render.Dxt5;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Pages d'atlas compressées en DXT5 : assets/sprites/&lt;page&gt;.png → &lt;page&gt;.zktx (voir {@link Dxt5}), lues par
 * {@code Sprites} à la place du PNG (4 fois moins de mémoire graphique, pas de décodage PNG au chargement).
 * Seules les pages plus récentes que leur .zktx sont recompressées ; les .zktx sans PNG sont supprimés.
 * <p>Usage : {@code CompressSprites assets/sprites}</p>
 */
public final class CompressSprites {

    private CompressSprites() {
    }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        Set<File> pages = new LinkedHashSet<>();
        File[] atlases = dir.listFiles((d, n) -> n.endsWith(".atlas"));
        if (atlases == null) throw new IOException("dossier absent : " + dir);
        for (File atlas : atlases) pages.addAll(pagesOf(atlas));
        // .zktx orphelins (atlas régénéré avec moins de pages, bibliothèque retirée)
        File[] old = dir.listFiles((d, n) -> n.endsWith(".zktx"));
        if (old != null) {
            for (File z : old) {
                File png = new File(dir, z.getName().replaceFirst("\\.zktx$", ".png"));
                if (!pages.contains(png) && z.delete()) System.out.println("  supprimé : " + z.getName());
            }
        }
        List<File> todo = new ArrayList<>();
        for (File png : pages) {
            File z = zktx(png);
            if (!z.exists() || z.lastModified() < png.lastModified()) todo.add(png);
        }
        System.out.println("DXT5 : " + todo.size() + " page(s) à compresser sur " + pages.size());
        if (todo.isEmpty()) return;
        long t0 = System.currentTimeMillis();
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors() - 1));
        List<Future<?>> jobs = new ArrayList<>();
        for (File png : todo) {
            jobs.add(ex.submit(() -> {
                compress(png, zktx(png));
                return null;
            }));
        }
        try {
            for (Future<?> f : jobs) f.get();
        } finally {
            ex.shutdown();
        }
        System.out.printf("DXT5 : %d page(s) compressée(s) en %.1f s%n", todo.size(), (System.currentTimeMillis() - t0) / 1000.0);
    }

    static File zktx(File png) {
        return new File(png.getParentFile(), png.getName().replaceFirst("\\.png$", ".zktx"));
    }

    /** Pages PNG d'un .atlas libGDX : les lignes qui finissent par .png. */
    static List<File> pagesOf(File atlas) throws IOException {
        List<File> out = new ArrayList<>();
        for (String line : Files.readAllLines(atlas.toPath(), StandardCharsets.UTF_8)) {
            String l = line.trim();
            if (l.endsWith(".png") && !l.contains(":")) out.add(new File(atlas.getParentFile(), l));
        }
        return out;
    }

    /** Compresse une page ; écrit d'abord dans un fichier temporaire (pas de .zktx tronqué si l'outil s'arrête). */
    static void compress(File png, File out) throws IOException {
        BufferedImage img = ImageIO.read(png);
        if (img == null) throw new IOException("PNG illisible : " + png);
        int w = img.getWidth(), h = img.getHeight();
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        byte[] blocks = Dxt5.encode(argb, w, h);
        File tmp = new File(out.getPath() + ".tmp");
        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(tmp), 1 << 16)) {
            Dxt5.writeZktx(os, blocks, w, h);
        }
        Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        System.out.println("  " + out.getName());
    }
}
