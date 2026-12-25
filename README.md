# WeeLife Line Art 1.0.3 para Android

O app transforma imagens em traços monocromáticos e os desenha em outros apps Android. A imagem pode vir da galeria ou ser pesquisada no Google Imagens pelo navegador integrado; imagens baixadas têm limite de 15 MB e exigem internet. O processamento é local e automático, sem IA.

Na primeira utilização, escolha o app de destino, selecione nele a ferramenta e confirme a área de desenho. O WeeLife salva essa área para o app e formato de tela; nas próximas imagens, prepara o desenho, abre o destino e começa a desenhar automaticamente. Se o app ou o formato da tela mudar, será necessário confirmar uma nova área. O WeeLife envia gestos, mas não escolhe ferramentas, cores ou espessuras no app de destino, que precisa aceitar toques.

## Novidades do Line Art

- Detecção de contornos aprimorada com redução automática de ruído e limiares adaptados à imagem.
- Rastreamento de traços melhorado para evitar conexões arbitrárias em cruzamentos.
- Área de desenho salva por app e reutilizada automaticamente nos próximos desenhos compatíveis.
- Depois da configuração inicial, selecionar uma imagem prepara o traçado, abre o app de destino e inicia o desenho.
- Limite ampliado para até 2.400 traços por imagem.

## WeeLife Party DJ

A aba **WeeLife Party DJ** oferece três fontes: arquivos de áudio do aparelho, busca de rádios online do diretório Radio Browser (somente streams HTTPS) e busca/vídeos do YouTube dentro da tela do app. Arquivos locais e rádios compatíveis podem continuar em segundo plano, com controles na notificação e foco de áudio do Android. A opção **Manter volume normal quando o jogo usar o áudio** evita que o Party DJ reduza ou pause a música ao receber uma perda de foco. O sistema ou o próprio jogo ainda podem interromper a reprodução. Ative as notificações para acessar os controles fora do app. O YouTube usa o player/site oficial incorporado e exige internet; a reprodução em segundo plano pode depender do YouTube, da conta e do dispositivo, e controles na notificação não são garantidos. A disponibilidade e os direitos do conteúdo de rádio dependem de cada emissora.

A reprodução sai pela saída de áudio selecionada pelo sistema (como o alto-falante ou fones). Para o microfone de outro app captar a música, o som precisa chegar fisicamente ao microfone; o Android não permite que este app force outro app a receber sua reprodução interna ou ignore as próprias regras de foco. Se o WeeLife Mic solicitar o foco, o Party DJ pode ser pausado pelo sistema. Essa prioridade não pode ser imposta por um app de terceiros.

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

O arquivo será `app/build/outputs/weelife/WeeLife Line Art v1.0.3.apk`. A tarefa remove os demais APKs da pasta de saída para manter somente o release atual. Localmente, o release usa a chave debug deste computador; o workflow do GitHub exige os secrets acima para assinar com a mesma chave.

Para publicar a versão, envie a tag correspondente ao `versionName`, por exemplo `v1.0.3`. Incremente sempre `versionCode` em `app/build.gradle.kts`, mesmo quando reiniciar ou alterar o formato de `versionName`.

## Usar

1. Ative **WeeLife Line Art** nas configurações de Acessibilidade do Android e escolha o app de desenho nas configurações do WeeLife.
2. Na primeira utilização para esse app e formato de tela, abra o app de destino, selecione nele a ferramenta, a cor e a espessura desejadas; depois marque a área de desenho uma vez e confirme. A área fica salva para esse app e é reutilizada enquanto o formato da tela for compatível.
3. Toque em **Escolher da galeria** ou em **Pesquisar imagens no Google**. No navegador integrado, pesquise, toque numa imagem para ampliar e mantenha-a pressionada para selecioná-la. Use apenas imagens que você tem direito de utilizar; a busca e o download precisam de internet. O app analisa e prepara os traços automaticamente, abre o destino selecionado e inicia o desenho na área salva. Se a área não estiver configurada ou o formato da tela mudar, o app pedirá para marcá-la novamente. **Ver contornos** continua disponível para conferência.
4. Para atualizar, toque em **Verificar atualização** na tela principal e confirme no instalador do Android.

O serviço só envia gestos ao app escolhido depois que o usuário seleciona a ferramenta e confirma manualmente a área ao menos uma vez para aquele app. Depois, a área confirmada é reutilizada para iniciar automaticamente os próximos desenhos. A imagem de referência é processada localmente, sem segmentação por IA ou captura automática da tela. A lista inclui apps instalados com ícone de inicialização, exceto o próprio WeeLife Line Art; alguns apps podem limitar, bloquear ou interpretar os gestos de forma diferente.

O cabeçalho dos menus e o atalho flutuante **WL** podem ser arrastados; as posições ficam salvas. O atalho permanece semitransparente quando o app de desenho perde o foco e volta à opacidade normal quando ele retorna. Ele abre controles sem sair do jogo: pausar, continuar ou parar o desenho e voltar às opções da área. **Trocar imagem / opções** abre a tela principal para selecionar outra imagem e preparar o plano; depois, volte ao app de desenho para iniciar. Durante o desenho, um painel mostra o progresso e mantém a tela ligada. Se o Android cancelar um gesto ou o app de desenho perder o foco, volte ao app de destino e toque em **Continuar**. O processador foi restaurado ao algoritmo do commit de 17/12: gradiente Sobel com supressão direcional e rastreamento de pixels de borda, gerando até 1.600 traços com até 120 pontos cada. A prévia permite conferir o resultado antes de desenhar; texturas muito complexas ainda podem gerar bordas que parecem ruído.
