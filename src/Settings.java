import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import javax.microedition.rms.RecordStore;

/** Ustawienia zapisywane w RMS. */
final class Settings {
    static int color = 0;          // indeks w Theme.PRESETS
    static boolean light;          // jasny styl
    static int gloss = 2;          // 0 brak, 1 delikatny, 2 mocny
    static boolean anim = true;
    static boolean blurBg = true;
    static boolean cp1250 = true;
    static int volume = 70;
    static boolean shuffle;
    static int repeat;             // 0 brak, 1 wszystko, 2 jeden
    static String musicRoot = "";  // "" = wszystkie pamieci
    static String cacheRoot = "";  // katalog cache okladek
    static boolean coverCache = true;

    private static final String STORE = "ap_set";
    private static final int VER = 2;

    static void load() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, false);
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(rs.getRecord(1)));
            if (in.readInt() != VER) return;
            color = in.readInt();
            light = in.readBoolean();
            gloss = in.readInt();
            anim = in.readBoolean();
            blurBg = in.readBoolean();
            cp1250 = in.readBoolean();
            volume = in.readInt();
            shuffle = in.readBoolean();
            repeat = in.readInt();
            musicRoot = in.readUTF();
            cacheRoot = in.readUTF();
            coverCache = in.readBoolean();
        } catch (Throwable t) {
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
    }

    static void save() {
        RecordStore rs = null;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(VER);
            o.writeInt(color);
            o.writeBoolean(light);
            o.writeInt(gloss);
            o.writeBoolean(anim);
            o.writeBoolean(blurBg);
            o.writeBoolean(cp1250);
            o.writeInt(volume);
            o.writeBoolean(shuffle);
            o.writeInt(repeat);
            o.writeUTF(musicRoot);
            o.writeUTF(cacheRoot);
            o.writeBoolean(coverCache);
            o.flush();
            byte[] b = bo.toByteArray();
            rs = RecordStore.openRecordStore(STORE, true);
            if (rs.getNumRecords() == 0) rs.addRecord(b, 0, b.length);
            else rs.setRecord(1, b, 0, b.length);
        } catch (Throwable t) {
        } finally {
            if (rs != null) try { rs.closeRecordStore(); } catch (Throwable t) { }
        }
    }
}
