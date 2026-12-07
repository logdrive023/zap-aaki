package br.com.aaki.zap;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Entrega ao WhatsApp (só leitura) o vídeo que está em cache/envio. */
public class Arquivos extends ContentProvider {
    static final String AUTORIDADE = "br.com.aaki.zap.arquivos";

    private File arquivo(Uri uri) throws FileNotFoundException {
        File pasta = new File(getContext().getCacheDir(), "envio");
        String nome = uri.getLastPathSegment();
        if (nome == null) throw new FileNotFoundException();
        File f = new File(pasta, nome);
        try {
            if (!f.getCanonicalPath().startsWith(pasta.getCanonicalPath() + File.separator)) throw new FileNotFoundException();
        } catch (IOException e) {
            throw new FileNotFoundException();
        }
        if (!f.exists()) throw new FileNotFoundException();
        return f;
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String modo) throws FileNotFoundException {
        return ParcelFileDescriptor.open(arquivo(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return MainActivity.tipoDe(uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment());
    }

    @Override
    public Cursor query(Uri uri, String[] colunas, String sel, String[] args, String ordem) {
        File f;
        try { f = arquivo(uri); } catch (FileNotFoundException e) { return null; }
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{f.getName(), f.length()});
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
