package br.com.aaki.zap;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * O app é o editor web (assets/web/app.html) dentro de um WebView.
 * O Java só faz o que a página não consegue: escolher vídeo, compartilhar e salvar na galeria.
 */
public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";
    static final int PEDIDO_VIDEO = 1;

    private WebView web;
    private ValueCallback<Uri[]> retornoArquivo;
    private Uri videoRecebido;

    @Override
    protected void onCreate(Bundle salvo) {
        super.onCreate(salvo);
        getWindow().setStatusBarColor(Color.parseColor("#F6F6F1"));
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#F6F6F1"));
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String caminho = u.getPath() == null ? "" : u.getPath().replaceFirst("^/", "");
                try {
                    if (caminho.equals("entrada") && videoRecebido != null) {
                        InputStream in = getContentResolver().openInputStream(videoRecebido);
                        String tipo = getContentResolver().getType(videoRecebido);
                        return new WebResourceResponse(tipo == null ? "video/mp4" : tipo, null, in);
                    }
                    if (caminho.isEmpty()) caminho = "app.html";
                    if (caminho.contains("..")) throw new IOException("caminho inválido");
                    return new WebResourceResponse(tipoDe(caminho), "utf-8", getAssets().open("web/" + caminho));
                } catch (IOException | SecurityException e) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Nao encontrado", null, null);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (ActivityNotFoundException ignored) { }
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                entregaVideoRecebido();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (retornoArquivo != null) retornoArquivo.onReceiveValue(null);
                retornoArquivo = cb;
                Intent i;
                if (p.isCaptureEnabled()) {
                    i = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
                    i.putExtra(MediaStore.EXTRA_DURATION_LIMIT, 30);
                } else {
                    i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("video/*");
                }
                try {
                    startActivityForResult(i, PEDIDO_VIDEO);
                    return true;
                } catch (ActivityNotFoundException e) {
                    retornoArquivo = null;
                    return false;
                }
            }
        });

        web.addJavascriptInterface(new Ponte(), "ZapNative");
        recebe(getIntent());
        web.loadUrl("https://" + HOST + "/app.html");
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (recebe(i)) entregaVideoRecebido();
    }

    private boolean recebe(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return false;
        Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u == null) return false;
        videoRecebido = u;
        return true;
    }

    private void entregaVideoRecebido() {
        if (videoRecebido == null) return;
        web.evaluateJavascript(
            "fetch('/entrada?'+Date.now()).then(r=>r.blob()).then(b=>zapCarregar(new File([b],'video',{type:b.type})))", null);
    }

    @Override
    protected void onActivityResult(int pedido, int resultado, Intent dados) {
        super.onActivityResult(pedido, resultado, dados);
        if (pedido != PEDIDO_VIDEO || retornoArquivo == null) return;
        Uri[] r = null;
        if (resultado == RESULT_OK && dados != null && dados.getData() != null) r = new Uri[]{dados.getData()};
        retornoArquivo.onReceiveValue(r);
        retornoArquivo = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("window.zapVoltar && zapVoltar()", r -> {
            if (!"true".equals(r)) MainActivity.super.onBackPressed();
        });
    }

    static String tipoDe(String nome) {
        if (nome.endsWith(".html")) return "text/html";
        if (nome.endsWith(".svg")) return "image/svg+xml";
        if (nome.endsWith(".js")) return "text/javascript";
        if (nome.endsWith(".css")) return "text/css";
        if (nome.endsWith(".png")) return "image/png";
        if (nome.endsWith(".webm")) return "video/webm";
        if (nome.endsWith(".mp4")) return "video/mp4";
        return "application/octet-stream";
    }

    static String nomeSeguro(String nome) {
        return nome.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /** Métodos chamados pela página (window.ZapNative). */
    class Ponte {
        @JavascriptInterface
        public String share(String base64, String tipo, String nome, boolean whatsapp) {
            try {
                nome = nomeSeguro(nome);
                File pasta = new File(getCacheDir(), "envio");
                pasta.mkdirs();
                File[] velhos = pasta.listFiles();
                if (velhos != null) for (File f : velhos) f.delete();
                try (FileOutputStream out = new FileOutputStream(new File(pasta, nome))) {
                    out.write(Base64.decode(base64, Base64.DEFAULT));
                }
                Uri uri = Uri.parse("content://" + Arquivos.AUTORIDADE + "/" + nome);
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType(tipo);
                i.putExtra(Intent.EXTRA_STREAM, uri);
                i.setClipData(ClipData.newRawUri(nome, uri));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                runOnUiThread(() -> {
                    if (whatsapp) {
                        for (String pacote : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
                            try {
                                i.setPackage(pacote);
                                startActivity(i);
                                return;
                            } catch (ActivityNotFoundException ignored) { }
                        }
                        i.setPackage(null);
                    }
                    startActivity(Intent.createChooser(i, "Mandar figurinha"));
                });
                return "ok";
            } catch (Exception e) {
                return "erro";
            }
        }

        @JavascriptInterface
        public String save(String base64, String tipo, String nome) {
            byte[] dados = Base64.decode(base64, Base64.DEFAULT);
            nome = nomeSeguro(nome);
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.Video.Media.DISPLAY_NAME, nome);
                    cv.put(MediaStore.Video.Media.MIME_TYPE, tipo);
                    cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Zap.aaki");
                    Uri u = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv);
                    if (u == null) return "erro";
                    try (OutputStream out = getContentResolver().openOutputStream(u)) {
                        if (out == null) return "erro";
                        out.write(dados);
                    }
                    return "ok";
                }
                // Android 8 e 9: sem permissão de armazenamento, guarda na pasta do app.
                File pasta = new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Zap.aaki");
                pasta.mkdirs();
                try (FileOutputStream out = new FileOutputStream(new File(pasta, nome))) { out.write(dados); }
                return "ok";
            } catch (Exception e) {
                return "erro";
            }
        }
    }
}
