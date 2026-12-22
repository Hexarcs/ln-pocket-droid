# LN Pocket Droid — migração mainframe → ADM

Preparado para a publicação agendada (GitHub + Play Store assinado na ADM).
Nada aqui publica sozinho: migração é só copiar o projeto e buildar.

## O que migrar

- Projeto: `~/ln-pocket-droid/` na mainframe (git local, tag `v0.1.0`).
- Ícone novo (servidor com anteninha no bolso, raio como estampa):
  mipmaps legados + adaptive icon + fastlane 512 — já aplicado no
  repo da mainframe (`app/src/main/res/...` e
  `fastlane/metadata/android/.../images/icon.png`), junto com o botão
  Help (3 comandos copiáveis: proot Debian, phoenixd, chave limited).
  Build debug offline conferido na mainframe.
- NÃO migrar: `local.properties` (aponta pro SDK da mainframe),
  `.gradle/`, `build/`, `app/build/`, keystore/`keystore.properties`
  (segredo fica onde está; na ADM reusar a upload key existente sem ler valores).

## Passos na ADM

1. Copiar o projeto (rsync via mainframe, ADM só acessível por ela):
   `rsync -a --exclude local.properties --exclude .gradle --exclude build --exclude app/build ~/ln-pocket-droid/ zelokozvn:~/ln-pocket-droid/`
2. Na ADM, criar `local.properties` com o SDK dela
   (`sdk.dir=/home/zeloko_adm/Android/Sdk` — conferir o caminho real).
3. Abrir no Android Studio da ADM ou buildar por linha de comando:
   `./gradlew assembleDebug --offline` (cache primeiro; se faltar
   dependência, um build online único e depois offline).
4. Conferir o ícone no launcher (adaptive: fundo `#080D1A`,
   foreground com anteninha visível dentro da máscara).
5. Build assinado de release reusando a upload key já configurada na ADM
   (mesma dos POS), sem ler nem copiar valores de segredo.
6. Só então: criar repo `Hexarcs/ln-pocket-droid` no GitHub, push
   `main`/`master` + tag, e subir o AAB na Play Store.
   Relógio do F-Droid oficial: ~6 meses a partir do repo público
   (fastlane já no repo, ícone 512 incluído).

## Conferências antes de publicar

- `applicationId` `br.hexarcs.lnpocketdroid`, versão 0.1.0 (versionCode 1).
- Manifesto aponta `android:icon="@mipmap/ic_launcher"` e
  `android:roundIcon="@mipmap/ic_launcher_round"`.
- README detalhado do phoenixd no Termux já está no repo.
- Nenhum segredo rastreado no git (`.gitignore` cobre
  `local.properties`, `*.jks`, `keystore.properties`).
