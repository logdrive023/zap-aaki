# Zap.aaki — figurinha com som

Pega qualquer vídeo, corta o pedaço, coloca legenda e manda **com som** no WhatsApp, em formato de figurinha
(bolinha ou quadrado com borda branca). Grátis, sem cadastro, sem marca d'água, tudo no próprio celular.

> O WhatsApp não toca som em figurinha da aba de figurinhas. O Zap.aaki gera um **vídeo curto (MP4 512×512)
> com cara de figurinha**, que toca com som direto na conversa.

## O que tem aqui
| Pasta | O quê |
|---|---|
| `site/index.html` | Landing page (Zap.aaki) com download do APK |
| `site/app.html` | O editor: roda no navegador **e** dentro do APK (é o mesmo arquivo) |
| `site/zapaaki.apk` | APK pronto (~30 KB), assinado com a chave de teste |
| `android/` | App Android em Java puro: WebView + escolher vídeo + mandar no WhatsApp + salvar na galeria |

## Como funciona o editor
Canvas 512×512 desenha o vídeo recortado (bolinha/quadrado/inteiro), a borda branca e a legenda;
`MediaRecorder` grava o canvas + o áudio do vídeo (Web Audio) em MP4 (H.264 + AAC; cai para WebM se o aparelho não tiver MP4).
As figurinhas ficam no IndexedDB do aparelho ("Minhas figurinhas"). Nada vai para servidor.

## Gerar o APK
```powershell
powershell -ExecutionPolicy Bypass -File android\build-apk.ps1
```
Usa direto as ferramentas do Android SDK (aapt2, javac, d8, zipalign, apksigner) e grava `site/zapaaki.apk`.
O projeto também tem `build.gradle.kts` para abrir no Android Studio (`gradlew assembleRelease`).

Para a Play Store: gerar uma chave própria (fora do repositório) e trocar a assinatura.

## Rodar o site
```powershell
python -m http.server 5179 --directory site
```
