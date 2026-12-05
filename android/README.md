# WeeLife Line Art para Android

O app transforma uma imagem escolhida pelo usuário em traços monocromáticos e os reproduz no app escolhido pelo usuário. As imagens podem ser escolhidas pelo seletor de fotos do Android ou pesquisadas no Google Imagens por um navegador integrado ao app; a imagem escolhida é baixada para o aparelho e tem limite de 15 MB. A busca e o download precisam de internet. O traçado é calculado localmente por detecção de bordas, sem IA. O app não reconhece a tela nem altera ferramentas, cores ou espessuras: o usuário escolhe um app instalado, marca a área manualmente e seleciona nele a ferramenta desejada. O app de destino precisa aceitar gestos de toque.

## Atualizar pelo GitHub

O app verifica atualizações no GitHub Release em `deusasuprema/Traco-Automatico`. O workflow `.github/workflows/release-android.yml` publica automaticamente um GitHub Release quando uma tag `v<versionName>` é enviada, anexando `WeeLife Line Art v<versionName>.apk` e registrando o `versionCode` nos metadados do release. O atualizador usa esse código crescente para reconhecer atualizações mesmo quando o formato visual do `versionName` muda.

Antes de publicar, configure no GitHub os secrets `ANDROID_SIGNING_KEY_BASE64`, `ANDROID_SIGNING_STORE_PASSWORD`, `ANDROID_SIGNING_KEY_ALIAS` e `ANDROID_SIGNING_KEY_PASSWORD` com a mesma chave usada nas versões já instaladas. Para enviar a chave debug deste computador diretamente ao GitHub CLI sem imprimir o conteúdo no terminal:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.android\debug.keystore")) | gh secret set ANDROID_SIGNING_KEY_BASE64
```

Para a chave debug padrão, configure também `ANDROID_SIGNING_STORE_PASSWORD` e `ANDROID_SIGNING_KEY_PASSWORD` como `android`, e `ANDROID_SIGNING_KEY_ALIAS` como `androiddebugkey`. Não troque essa chave: o Android não aceita atualizar um app com um APK assinado por outra chave. A publicação falha com uma mensagem explícita se os secrets estiverem ausentes ou se a tag não corresponder à versão do app. Depois do download, o Android exige que o usuário permita a instalação dessa fonte e confirme a instalação; apps comuns não podem instalar atualizações silenciosamente.

## Gerar o APK

Com JDK 17 e Android SDK 35 instalados, abra esta pasta (`android`) no terminal e execute:

```powershell
.\gradlew.bat prepareReleaseApk
```

O arquivo será `app/build/outputs/weelife/WeeLife Line Art v1.0.1.apk`. A tarefa remove os demais APKs da pasta de saída para manter somente o release atual. Localmente, o release usa a chave debug deste computador; o workflow do GitHub exige os secrets acima para assinar com a mesma chave.

Para publicar a versão, envie a tag correspondente ao `versionName`, por exemplo `v1.0.1`. Incremente sempre `versionCode` em `app/build.gradle.kts`, mesmo quando reiniciar ou alterar o formato de `versionName`.

## Usar

1. Toque em **Escolher da galeria** ou em **Pesquisar imagens no Google**. No navegador integrado, pesquise, toque numa imagem para ampliar e mantenha-a pressionada para selecioná-la. Use apenas imagens que você tem direito de utilizar; a busca e o download precisam de internet. Use **Remover imagem** para limpar a seleção. O app sugere um nível de detalhe com base nas bordas encontradas, que você pode ajustar. Depois de preparar, toque em **Ver contornos** para conferir o traçado monocromático.
2. Ative **WeeLife Line Art** nas configurações de Acessibilidade do Android.
3. Volte ao app e toque em **Preparar desenho**.
4. Abra o app de destino escolhido nas configurações.
5. Escolha um dos três modos de área: **Tocar em dois cantos**, **Área automática (moldura ajustada à tela do jogo da imagem de referência)** ou **Arrastar para marcar**. Confira a prévia e escolha **Usar esta área**; se necessário, marque novamente.
6. Antes de iniciar, selecione manualmente no app de destino a ferramenta, a cor e a espessura desejadas. O app envia os traços como gestos e não altera esses controles.
7. Para atualizar, toque em **Verificar atualização** na tela principal e confirme no instalador do Android.

O serviço só envia gestos ao app escolhido após o usuário marcar e confirmar manualmente a área. A imagem de referência é processada localmente, sem segmentação por IA ou captura automática da tela. A lista inclui apps instalados com ícone de inicialização, exceto o próprio WeeLife Line Art; alguns apps podem limitar, bloquear ou interpretar os gestos de forma diferente.

O cabeçalho dos menus e o atalho flutuante **WL** podem ser arrastados; as posições ficam salvas. O atalho abre controles sem sair do jogo: pausar, continuar ou parar o desenho e voltar às opções da área. **Trocar imagem / opções** abre a tela principal para selecionar outra imagem e preparar o plano; depois, volte ao app de desenho para iniciar. Durante o desenho, um painel mostra o progresso e mantém a tela ligada. Se o Android cancelar um gesto ou o app de desenho perder o foco, volte ao app de destino e toque em **Continuar**. O plano aceita até 1.600 traços por imagem; um nível de detalhe maior também pode gerar mais ruído e deixar o desenho mais demorado.

Enquanto a Acessibilidade estiver ativada, uma notificação persistente mantém um serviço em primeiro plano para reduzir o encerramento pelo sistema ao fechar a tela principal. Em aparelhos Xiaomi, também permita o início automático e a execução sem restrições de bateria para o WeeLife Line Art; se o MIUI ainda encerrar o processo ao removê-lo das tarefas recentes, bloqueie o app nessa tela.
