package br.com.aaki.zap;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Coleções de figurinhas no formato oficial que o WhatsApp lê
 * (o mesmo contrato do exemplo "Sticker pack" da Meta).
 * Arquivos: files/pacotes/{id}/meta.json, tray.png e as figurinhas .webp.
 */
public class Pacotes extends ContentProvider {
    static final String AUTORIDADE = "br.com.aaki.zap.stickers";
    static final String SITE = "https://logdrive023.github.io/zap-aaki/";

    static File raiz(File filesDir) { return new File(filesDir, "pacotes"); }

    static boolean nomeValido(String s) { return s != null && s.matches("[A-Za-z0-9._-]{1,80}") && !s.contains(".."); }

    private File raiz() { return raiz(getContext().getFilesDir()); }

    private JSONObject meta(String id) {
        if (!nomeValido(id)) return null;
        File f = new File(new File(raiz(), id), "meta.json");
        if (!f.exists()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int lido = 0;
            while (lido < b.length) { int n = in.read(b, lido, b.length - lido); if (n < 0) break; lido += n; }
            return new JSONObject(new String(b, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    private List<JSONObject> todos() {
        List<JSONObject> lista = new ArrayList<>();
        File[] pastas = raiz().listFiles();
        if (pastas != null) for (File p : pastas) { JSONObject m = meta(p.getName()); if (m != null) lista.add(m); }
        return lista;
    }

    private static final String[] COLUNAS_PACOTE = {
        "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
        "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email",
        "sticker_pack_publisher_website", "sticker_pack_privacy_policy_website",
        "sticker_pack_license_agreement_website", "image_data_version",
        "whatsapp_will_not_cache_stickers", "animated_sticker_pack"
    };

    private Cursor cursorPacotes(List<JSONObject> lista) {
        MatrixCursor c = new MatrixCursor(COLUNAS_PACOTE);
        for (JSONObject m : lista) {
            c.addRow(new Object[]{
                m.optString("id"), m.optString("nome"), "Zap.aaki", "tray.png",
                "", "", "", SITE, "", "", m.optString("versao", "1"), 0, 1
            });
        }
        return c;
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public Cursor query(Uri uri, String[] colunas, String sel, String[] args, String ordem) {
        List<String> seg = uri.getPathSegments();
        if (seg.size() == 1 && "metadata".equals(seg.get(0))) return cursorPacotes(todos());
        if (seg.size() == 2 && "metadata".equals(seg.get(0))) {
            List<JSONObject> um = new ArrayList<>();
            JSONObject m = meta(seg.get(1));
            if (m != null) um.add(m);
            return cursorPacotes(um);
        }
        if (seg.size() == 2 && "stickers".equals(seg.get(0))) {
            MatrixCursor c = new MatrixCursor(new String[]{"sticker_file_name", "sticker_emoji", "sticker_accessibility_text"});
            JSONObject m = meta(seg.get(1));
            if (m != null) {
                JSONArray figs = m.optJSONArray("figurinhas");
                for (int i = 0; figs != null && i < figs.length(); i++) {
                    JSONObject f = figs.optJSONObject(i);
                    JSONArray em = f.optJSONArray("emojis");
                    StringBuilder emojis = new StringBuilder();
                    for (int k = 0; em != null && k < em.length(); k++) { if (k > 0) emojis.append(','); emojis.append(em.optString(k)); }
                    c.addRow(new Object[]{f.optString("arquivo"), emojis.length() > 0 ? emojis.toString() : "😂", "Figurinha"});
                }
            }
            return c;
        }
        return null;
    }

    @Override
    public AssetFileDescriptor openAssetFile(Uri uri, String modo) throws FileNotFoundException {
        List<String> seg = uri.getPathSegments();
        if (seg.size() != 3 || !"stickers_asset".equals(seg.get(0))) throw new FileNotFoundException();
        String id = seg.get(1), nome = seg.get(2);
        if (!nomeValido(id) || !nomeValido(nome)) throw new FileNotFoundException();
        File f = new File(new File(raiz(), id), nome);
        if (!f.exists()) throw new FileNotFoundException();
        return new AssetFileDescriptor(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY), 0, f.length());
    }

    @Override
    public String getType(Uri uri) {
        List<String> seg = uri.getPathSegments();
        if (seg.isEmpty()) return null;
        switch (seg.get(0)) {
            case "metadata":
                return (seg.size() == 1 ? "vnd.android.cursor.dir/vnd." : "vnd.android.cursor.item/vnd.") + AUTORIDADE + ".metadata";
            case "stickers":
                return "vnd.android.cursor.dir/vnd." + AUTORIDADE + ".stickers";
            case "stickers_asset":
                return seg.get(seg.size() - 1).endsWith(".png") ? "image/png" : "image/webp";
            default:
                return null;
        }
    }

    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
