package hammerfest.render;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Fichiers .zktx des pages d'atlas compressées (KTX 1.1 zippé, comme libGDX : longueur sur 4 octets puis le KTX, le
 * tout en gzip), en DXT5 ({@link Dxt5}, ordinateurs) ou en ETC2 ({@link Etc2}, Raspberry Pi). Les deux formats font 16
 * octets par bloc de 4 × 4 pixels. Sans dépendance à libGDX.
 */
public final class Zktx {

    private static final int GL_RGBA = 0x1908;
    private static final byte[] KTX_ID = {(byte) 0xAB, 'K', 'T', 'X', ' ', '1', '1', (byte) 0xBB, '\r', '\n', 0x1A, '\n'};

    private Zktx() {
    }

    /** Taille des données compressées d'une image (DXT5 comme ETC2 RGBA8 : 16 octets par bloc entamé). */
    public static int size(int w, int h) {
        return ((w + 3) / 4) * ((h + 3) / 4) * 16;
    }

    /** Image compressée lue d'un .zktx : format OpenGL, dimensions et blocs (tampon direct, prêt pour OpenGL). */
    public static final class Image {
        public final int format, width, height;
        public final ByteBuffer data;

        Image(int format, int width, int height, ByteBuffer data) {
            this.format = format;
            this.width = width;
            this.height = height;
            this.data = data;
        }
    }

    /** Écrit un .zktx : gzip( longueur du KTX sur 4 octets, puis KTX 1.1 à un niveau ). */
    public static void write(OutputStream os, int glFormat, byte[] blocks, int w, int h) throws IOException {
        ByteBuffer ktx = ByteBuffer.allocate(64 + 4 + blocks.length).order(ByteOrder.LITTLE_ENDIAN);
        ktx.put(KTX_ID);
        ktx.putInt(0x04030201); // ordre des octets
        ktx.putInt(0); // glType : 0 = compressé
        ktx.putInt(1); // glTypeSize
        ktx.putInt(0); // glFormat
        ktx.putInt(glFormat);
        ktx.putInt(GL_RGBA); // glBaseInternalFormat
        ktx.putInt(w);
        ktx.putInt(h);
        ktx.putInt(0); // profondeur
        ktx.putInt(0); // éléments de tableau
        ktx.putInt(1); // faces
        ktx.putInt(1); // niveaux de mipmap
        ktx.putInt(0); // clés / valeurs
        ktx.putInt(blocks.length);
        ktx.put(blocks);
        GZIPOutputStream gz = new GZIPOutputStream(os, 1 << 16);
        int len = ktx.position();
        gz.write(new byte[]{(byte) (len >>> 24), (byte) (len >>> 16), (byte) (len >>> 8), (byte) len});
        gz.write(ktx.array(), 0, len);
        gz.finish();
    }

    /** Lit un .zktx écrit par {@link #write} (DXT5 ou ETC2 RGBA8, un seul niveau). */
    public static Image read(InputStream is) throws IOException {
        DataInputStream in = new DataInputStream(new GZIPInputStream(is, 1 << 16));
        int len = in.readInt();
        byte[] head = new byte[64];
        in.readFully(head);
        ByteBuffer hb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < KTX_ID.length; i++) {
            if (hb.get(i) != KTX_ID[i]) throw new IOException("pas un fichier KTX");
        }
        if (hb.getInt(12) != 0x04030201) hb.order(ByteOrder.BIG_ENDIAN);
        int format = hb.getInt(28), w = hb.getInt(36), h = hb.getInt(40), kv = hb.getInt(60);
        if (format != Dxt5.GL_COMPRESSED_RGBA_S3TC_DXT5 && format != Etc2.GL_COMPRESSED_RGBA8_ETC2_EAC) {
            throw new IOException("KTX ni DXT5 ni ETC2 : 0x" + Integer.toHexString(format));
        }
        in.skipBytes(kv);
        byte[] sz = new byte[4];
        in.readFully(sz);
        int size = ByteBuffer.wrap(sz).order(hb.order()).getInt();
        if (size != size(w, h) || size > len) throw new IOException("taille de page compressée inattendue : " + size);
        ByteBuffer data = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
        byte[] chunk = new byte[1 << 16];
        int left = size;
        while (left > 0) {
            int n = in.read(chunk, 0, Math.min(chunk.length, left));
            if (n < 0) throw new IOException("fichier KTX tronqué");
            data.put(chunk, 0, n);
            left -= n;
        }
        data.flip();
        return new Image(format, w, h, data);
    }
}
