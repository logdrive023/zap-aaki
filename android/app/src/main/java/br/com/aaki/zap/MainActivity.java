package br.com.aaki.zap;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * O app é o editor web (assets/web/app.html) dentro de um WebView.
 * O Java faz o que a página não consegue: escolher arquivo, microfone, baixar link,
 * salvar na galeria, compartilhar e criar a coleção de figurinhas no WhatsApp.
 */
public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";
    static final int PEDIDO_ARQUIVO = 1, PEDIDO_PACOTE = 2, PEDIDO_MIC = 3;
    static final String[] WHATSAPPS = {"com.whatsapp", "com.whatsapp.w4b"};

    private WebView web;
    private ValueCallback<Uri[]> retornoArquivo;
    private PermissionRequest pedidoMic;
    private Uri arquivoRecebido;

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
                    if (caminho.equals("entrada") && arquivoRecebido != null) {
                        InputStream in = getContentResolver().openInputStream(arquivoRecebido);
                        String tipo = getContentResolver().getType(arquivoRecebido);
                        return new WebResourceResponse(tipo == null ? "video/mp4" : tipo, null, in);
                    }
                    if (caminho.equals("baixar")) return baixar(u.getQueryParameter("url"));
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
                entregaArquivoRecebido();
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
                    List<String> tipos = new ArrayList<>();
                    for (String t : p.getAcceptTypes()) if (t != null && !t.trim().isEmpty()) tipos.add(t.trim());
                    i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    if (tipos.size() == 1) i.setType(tipos.get(0));
                    else {
                        i.setType("*/*");
                        if (!tipos.isEmpty()) i.putExtra(Intent.EXTRA_MIME_TYPES, tipos.toArray(new String[0]));
                    }
                }
                try {
                    startActivityForResult(i, PEDIDO_ARQUIVO);
                    return true;
                } catch (ActivityNotFoundException e) {
                    retornoArquivo = null;
                    return false;
                }
            }

            @Override
            public void onPermissionRequest(PermissionRequest req) {
                runOnUiThread(() -> {
                    if (!Arrays.asList(req.getResources()).contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) { req.deny(); return; }
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        req.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                    } else {
                        pedidoMic = req;
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PEDIDO_MIC);
                    }
                });
            }
        });

        web.addJavascriptInterface(new Ponte(), "ZapNative");
        recebe(getIntent());
        web.loadUrl("https://" + HOST + "/app.html");
    }

    /** Baixa um link (MP3, vídeo) para a página, sem o bloqueio de CORS do navegador. */
    private WebResourceResponse baixar(String endereco) {
        try {
            if (endereco == null || !endereco.matches("(?i)^https?://.+")) throw new IOException("url");
            HttpURLConnection con = (HttpURLConnection) new URL(endereco).openConnection();
            con.setInstanceFollowRedirects(true);
            con.setConnectTimeout(15000);
            con.setReadTimeout(30000);
            con.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) ZapAaki/1.0");
            int codigo = con.getResponseCode();
            if (codigo >= 400) throw new IOException("http " + codigo);
            long tam = con.getContentLengthLong();
            if (tam > 40L * 1024 * 1024) throw new IOException("grande");
            String tipo = con.getContentType();
            if (tipo != null && tipo.contains(";")) tipo = tipo.substring(0, tipo.indexOf(';')).trim();
            return new WebResourceResponse(tipo == null ? "application/octet-stream" : tipo, null, con.getInputStream());
        } catch (Exception e) {
            return new WebResourceResponse("text/plain", "utf-8", 502, "Falhou", null, null);
        }
    }

    @Override
    public void onRequestPermissionsResult(int pedido, String[] perms, int[] res) {
        super.onRequestPermissionsResult(pedido, perms, res);
        if (pedido != PEDIDO_MIC || pedidoMic == null) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED)
            pedidoMic.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
        else pedidoMic.deny();
        pedidoMic = null;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (recebe(i)) entregaArquivoRecebido();
    }

    private boolean recebe(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return false;
        Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u == null) return false;
        arquivoRecebido = u;
        return true;
    }

    private void entregaArquivoRecebido() {
        if (arquivoRecebido == null) return;
        web.evaluateJavascript(
            "fetch('/entrada?'+Date.now()).then(r=>r.blob()).then(b=>zapCarregar(new File([b],'arquivo',{type:b.type})))", null);
        arquivoRecebido = null;
    }

    private void js(String codigo) {
        runOnUiThread(() -> web.evaluateJavascript(codigo, null));
    }

    @Override
    protected void onActivityResult(int pedido, int resultado, Intent dados) {
        super.onActivityResult(pedido, resultado, dados);
        if (pedido == PEDIDO_ARQUIVO && retornoArquivo != null) {
            Uri[] r = null;
            if (resultado == RESULT_OK && dados != null && dados.getData() != null) r = new Uri[]{dados.getData()};
            retornoArquivo.onReceiveValue(r);
            retornoArquivo = null;
        } else if (pedido == PEDIDO_PACOTE) {
            String erro = dados == null ? null : dados.getStringExtra("validation_error");
            if (resultado == RESULT_OK) js("window.zapResultadoPacote&&zapResultadoPacote('ok')");
            else if (erro != null) js("window.zapResultadoPacote&&zapResultadoPacote('erro'," + JSONObject.quote(erro) + ")");
            else js("window.zapResultadoPacote&&zapResultadoPacote('cancelado')");
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("window.zapVoltar && zapVoltar()", r -> {
            if (!"true".equals(r)) MainActivity.super.onBackPressed();
        });
    }

    private String whatsappInstalado() {
        for (String p : WHATSAPPS) {
            try { getPackageManager().getPackageInfo(p, 0); return p; } catch (PackageManager.NameNotFoundException ignored) { }
        }
        return null;
    }

    static String tipoDe(String nome) {
        if (nome.endsWith(".html")) return "text/html";
        if (nome.endsWith(".svg")) return "image/svg+xml";
        if (nome.endsWith(".js")) return "text/javascript";
        if (nome.endsWith(".css")) return "text/css";
        if (nome.endsWith(".png")) return "image/png";
        if (nome.endsWith(".webp")) return "image/webp";
        if (nome.endsWith(".webm")) return "video/webm";
        if (nome.endsWith(".mp4")) return "video/mp4";
        if (nome.endsWith(".m4a")) return "audio/mp4";
        if (nome.endsWith(".ogg")) return "audio/ogg";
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
                        for (String pacote : WHATSAPPS) {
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

        /** Salva na galeria (vídeo), em Música (som) ou em Imagens, pasta Zap.aaki. */
        @JavascriptInterface
        public String save(String base64, String tipo, String nome) {
            byte[] dados = Base64.decode(base64, Base64.DEFAULT);
            nome = nomeSeguro(nome);
            boolean som = tipo != null && tipo.startsWith("audio");
            boolean imagem = tipo != null && tipo.startsWith("image");
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, nome);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, tipo);
                    Uri colecao;
                    if (som) {
                        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Zap.aaki");
                        colecao = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                    } else if (imagem) {
                        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Zap.aaki");
                        colecao = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                    } else {
                        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Zap.aaki");
                        colecao = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                    }
                    Uri u = getContentResolver().insert(colecao, cv);
                    if (u == null) return "erro";
                    try (OutputStream out = getContentResolver().openOutputStream(u)) {
                        if (out == null) return "erro";
                        out.write(dados);
                    }
                    return "ok";
                }
                // Android 8 e 9: sem permissão de armazenamento, guarda na pasta do app.
                File pasta = new File(getExternalFilesDir(som ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_MOVIES), "Zap.aaki");
                pasta.mkdirs();
                try (FileOutputStream out = new FileOutputStream(new File(pasta, nome))) { out.write(dados); }
                return "ok";
            } catch (Exception e) {
                return "erro";
            }
        }

        @JavascriptInterface
        public void abrirWhatsApp() {
            String p = whatsappInstalado();
            if (p == null) return;
            Intent i = getPackageManager().getLaunchIntentForPackage(p);
            if (i != null) runOnUiThread(() -> startActivity(i));
        }

        /* ---------- coleção de figurinhas (pacote oficial do WhatsApp) ---------- */

        @JavascriptInterface
        public String limparPacote(String id) {
            if (!Pacotes.nomeValido(id)) return "erro";
            File pasta = new File(Pacotes.raiz(getFilesDir()), id);
            File[] fs = pasta.listFiles();
            if (fs != null) for (File f : fs) f.delete();
            pasta.mkdirs();
            return "ok";
        }

        @JavascriptInterface
        public String gravarArquivo(String id, String nome, String base64) {
            if (!Pacotes.nomeValido(id) || !Pacotes.nomeValido(nome)) return "erro";
            File pasta = new File(Pacotes.raiz(getFilesDir()), id);
            pasta.mkdirs();
            try (FileOutputStream out = new FileOutputStream(new File(pasta, nome))) {
                out.write(Base64.decode(base64, Base64.DEFAULT));
                return "ok";
            } catch (IOException e) {
                return "erro";
            }
        }

        @JavascriptInterface
        public String adicionarPacote(String metaJson) {
            try {
                JSONObject m = new JSONObject(metaJson);
                String id = m.getString("id");
                if (!Pacotes.nomeValido(id)) return "erro";
                File pasta = new File(Pacotes.raiz(getFilesDir()), id);
                pasta.mkdirs();
                try (FileOutputStream out = new FileOutputStream(new File(pasta, "meta.json"))) {
                    out.write(m.toString().getBytes(StandardCharsets.UTF_8));
                }
                String pacote = whatsappInstalado();
                if (pacote == null) return "sem-whatsapp";
                Intent i = new Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK");
                i.putExtra("sticker_pack_id", id);
                i.putExtra("sticker_pack_authority", Pacotes.AUTORIDADE);
                i.putExtra("sticker_pack_name", m.optString("nome"));
                i.setPackage(pacote);
                runOnUiThread(() -> {
                    try {
                        startActivityForResult(i, PEDIDO_PACOTE);
                    } catch (ActivityNotFoundException e) {
                        js("window.zapResultadoPacote&&zapResultadoPacote('erro','Atualize o WhatsApp')");
                    }
                });
                return "ok";
            } catch (Exception e) {
                return "erro";
            }
        }
    }
}
