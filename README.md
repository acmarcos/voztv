# VozTV (sem login do Google)

Assistente de voz em português para o receptor UniTV V10: abre apps, toca músicas no
YouTube, controla volume/mídia e responde perguntas simples.

**Não existe login/conta Google neste app.** Ele também não usa Firebase nem chave de API.

## Gerar o APK

### Opção A – Android Studio
1. Abra a pasta do projeto (File > Open) e aguarde o sync (ele cria o `gradlew` sozinho).
2. Menu **Build > Build APK(s)** (ou `Build > Generate Signed App Bundle / APK` se preferir).
3. O arquivo fica em `app/build/outputs/apk/release/app-release.apk`
   (ou `.../debug/app-debug.apk` se escolher a variante debug).

### Opção B – GitHub Actions (sem instalar nada)
1. Crie um repositório no GitHub e envie estes arquivos.
2. Aba **Actions > Gerar APK > Run workflow**.
3. Baixe o APK em **Artifacts > VozTV-apk**.

## Instalar no UniTV V10
- Pendrive: copie o APK, abra com um gerenciador de arquivos no receptor e permita
  "instalar apps de fontes desconhecidas".
- Ou ADB: `adb connect IP_DO_RECEPTOR:5555` e `adb install -r app-release.apk`.

## Observações
- O reconhecimento de voz usa o serviço de voz instalado no aparelho. Se o receptor não
  tiver um (aparece "Serviço de voz não disponível"), use o campo de texto do app.
- Respostas de IA (perguntas gerais) estão em modo offline limitado.
