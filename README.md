# Zap.aaki — figurinha com som

Vídeo ou foto + som (sua voz, MP3, link ou o som do vídeo) → figurinha animada, organizada em **coleções**
que entram no WhatsApp com um toque ("Adicionar ao WhatsApp", API oficial de pacotes de figurinhas).
Grátis, sem cadastro, sem marca d'água, tudo no próprio celular.

> **Sobre o som:** o WhatsApp tem figurinha com som nativa (nov/2026), mas não oferece API para um app
> colocar o som dentro dela. Por isso cada figurinha sai em 3 arquivos: o **WebP animado** (vai para a
> coleção), o **vídeo MP4** e o **som M4A**. O botão "Pôr o som no WhatsApp" salva os dois últimos e mostra
> os 3 passos dentro do WhatsApp (Criar → 🔊 → Arquivo). Não usamos protocolo não oficial (risco de banir a conta).

## O que tem aqui
| Pasta | O quê |
|---|---|
| `site/index.html` | Landing page (Zap.aaki) com download do APK |
| `site/app.html` | O editor: coleções, som de várias fontes, WebP animado. Roda no navegador **e** dentro do APK |
| `site/zapaaki.apk` | APK pronto (~30 KB), assinado com a chave de teste |
| `android/` | App Android em Java puro: WebView + coleção no WhatsApp (`Pacotes.java`) + microfone + baixar link + salvar |

## Como funciona o editor
- Canvas 512×512 desenha a figurinha **transparente** (quadrado, bolinha ou sem borda, com borda branca e legenda).
- Durante a gravação, os quadros viram `ImageBitmap`; depois são codificados em WebP com a maior qualidade que
  cabe em **500 KB** e montados num **WebP animado** (VP8X + ANIM + ANMF) no próprio navegador.
- Ao mesmo tempo, `MediaRecorder` grava o MP4 (H.264 + AAC) e o som sozinho (M4A), mixando via Web Audio
  o som do vídeo ou o som escolhido (microfone, arquivo ou link).
- Efeitos de voz em tempo real no Web Audio: esquilo/monstro (pitch shift com linhas de atraso moduladas),
  robô (modulação em anel + atraso curto), eco e rádio (filtros + saturação). O efeito vai para o MP4 e o M4A.
- Coleções e figurinhas ficam no IndexedDB do aparelho. O WhatsApp exige de 3 a 30 por coleção: com 1 ou 2,
  o app completa com cópias (bytes diferentes, 1 ms a menos no último quadro) para a pessoa poder subir já com 1.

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
