# Teclado Amity

Modificação do [HeliBoard](https://github.com/HeliBorg/HeliBoard) 4.3-beta2, licença GPL-3.0 (ver `LICENSE`).
O código novo fica em `app/src/main/java/helium314/keyboard/latin/resposta/`.

    export TECLADO_KEYSTORE=/caminho/teclado.jks TECLADO_KEYSTORE_PASSWORD=...
    ./gradlew :app:assembleRelease

A chave de assinatura não pode ir para o repositório. Sem a mesma chave, o Android não instala
uma versão nova por cima da antiga. Aumente `versionCode` a cada versão enviada.

## Resposta com IA

Os pedidos vão para `BuildConfig.GEMINI_URL` (API do Google) só quando um botão é tocado.
A chave da API é digitada no app e fica criptografada pelo Android Keystore, nunca no código.
Na versão de teste (`debug`), `TECLADO_TEST_URL` aponta para um servidor local.

## Leitura da tela

`ScreenReader` é um serviço de acessibilidade que não pede eventos: só olha a tela em `read()`, quando a
pessoa toca em Responder ou acaba de enviar uma mensagem. Apps de `BlockedApps` e telas com senha não são lidos.
As conversas ficam em `ConversationMemory`, criptografadas pelo Android Keystore.

## Atualização

`Updater` procura em `BuildConfig.UPDATE_URL` só quando a pessoa toca em Atualizar. O ramo `apk` deste
repositório guarda os APKs, cada um com nome próprio, e o `versao.json` que aponta para o mais novo:

    {"code": 7, "name": "0.6", "notes": "O que mudou", "file": "TecladoAmity-0.6.apk", "size": bytes do APK, "sha256": "soma do APK"}

O Android só instala se o APK tiver a mesma chave de assinatura. Na versão de teste, `TECLADO_TEST_UPDATE_URL` muda o endereço.
