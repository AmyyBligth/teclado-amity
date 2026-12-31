# Teclado Amity

Teclado para Android em português, com um botão **Responder** que escreve uma resposta com IA. A pessoa lê, muda o que quiser e envia ela mesma. O teclado nunca envia nada sozinho.

É uma versão modificada do [HeliBoard](https://github.com/HeliBorg/HeliBoard) 4.3-beta2 (commit `1063863`), feita em dezembro de 2026. Não é um projeto oficial do HeliBoard, então problemas daqui não devem ir para lá. O texto original está em [README-HeliBoard.md](README-HeliBoard.md). O que ele diz sobre funcionar 100% sem internet não vale para esta versão.

## Baixar

Pegue o arquivo mais novo na [ramo `apk`](../../tree/apk). Depois disso, o botão **Atualizar** nas configurações do teclado busca as próximas.

## Quando usa a internet

- **Responder** e **Traduzir**: o texto vai para a API do Gemini, do Google, só quando o botão é tocado. No nível grátis, o Google pode usar os textos e pessoas podem ler. Não use com conversa íntima, senha ou dinheiro.
- **Atualizar**: baixa a versão nova deste repositório, só quando o botão é tocado.

Cada pessoa usa a própria chave do Gemini, digitada no app e guardada criptografada no celular.

## O que mudou

- Barra de resposta com os modos Próximos e Clientes, três respostas por toque para escolher, e tradutor
- Campo Personagem, onde a pessoa descreve o próprio jeito de falar, guardado só no celular e enviado junto com cada pedido de resposta
- Campo Sobre mim, com os fatos e opiniões que as respostas podem usar
- Aprende com as respostas que a pessoa muda antes de enviar, só se ela ligar o envio disso ao Google
- Usa o melhor modelo grátis do Gemini primeiro e passa para um mais simples quando o limite do dia acaba
- Leitura opcional da conversa na tela, com apps bloqueados (bancos, por exemplo) e um botão no teclado para desligar
- Aprende com as mensagens enviadas, guardadas criptografadas no celular
- Figurinhas, imagem de fundo e tema roxo
- Botão de atualizar

O código novo fica em `app/src/main/java/helium314/keyboard/latin/resposta/`. Para compilar, veja [COMO_COMPILAR.md](COMO_COMPILAR.md).

## Licença

GPL-3.0, como o HeliBoard ([LICENSE](LICENSE)). Partes que vêm do AOSP usam [Apache 2.0](LICENSE-Apache-2.0), e o ícone original usa [CC BY-SA 4.0](LICENSE-CC-BY-SA-4.0). Os créditos completos estão em [README-HeliBoard.md](README-HeliBoard.md).
