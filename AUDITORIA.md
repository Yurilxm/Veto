# Auditoria técnica do Veto

Data: 23/12/2026. Commit auditado: `8bc80de`. Nenhum código foi alterado durante a auditoria. As correções vieram depois, no branch `correcoes-auditoria`: veja o status abaixo. As seções 1 a 5 descrevem o projeto **antes** delas.

**Conclusão:** o projeto não compila a partir do git, porque faltam o manifest, os recursos e o wrapper do Gradle. Com esses arquivos recriados provisoriamente, ele compila e os 95 testes unitários passam. Mesmo assim, o fluxo principal tem defeitos graves: a tela de bloqueio não fecha após o PIN correto, o bloqueio pode ser burlado em menos de 2 segundos e um setup interrompido descarta o PIN.

## 0. Status das correções (23/12/2026)

| Lote | Status | Como foi verificado |
|---|---|---|
| 1. Voltar a compilar | Feito | build, testes e lint sem erros |
| 2. Tela de bloqueio (C2, A3, A4, M8) | Feito | testes unitários e emulador |
| 3. Setup (C4, C5, A1, A11) | Feito | retomada testada em todas as etapas; PIN e padrão no emulador |
| 4. Persistência (A6, A12, A10) | Feito | 200 gravações simultâneas sem perda; reset no emulador |
| 5. Serviço (C3, A9, A5, M7, M2) | Feito | burla, prazo, discador, atualização, desinstalação e reinício no emulador |
| 6. Segurança (A2, A8, M5, M6, M3, M4, B2) | Feito | testes unitários; A8 e M6 no emulador |
| 7. Navegação (A7, M1, M9, B3) | Feito | rotação, Voltar e app recém-instalado no emulador |
| 8. Cobertura restante | Feito | 183 unitários (eram 95) e 36 instrumentados (eram 3), incluindo todas as telas |
| 9. Limpeza (M10, B4 a B8) | Feito, menos `targetSdk` | Docker removido; release sem chave explica o que falta; dependências atualizadas |

Os lotes 2 a 7 saíram em um só commit, e não um por lote: dependem da mesma mudança no repositório.

Durante a validação apareceram e foram corrigidos dois problemas que não estavam na lista: toques rápidos no teclado perdiam dígitos do PIN, e eventos genéricos da tela de bloqueio podiam impedir o fim do prazo de ser aplicado.

A versão release foi testada no emulador com a chave de debug, só para o teste. O emulador usa Android 17: **nenhum aparelho físico, fabricante ou Android de 8 a 16 foi testado**.

### Para sua revisão

- **Textos e ícone:** o manifest e `res/` originais não foram encontrados. Os textos e o ícone são novos. O README explica como trocar o ícone.
- **Assinatura do release:** falta criar a sua chave, com `scripts/gerar-release.ps1` (quinta rodada). Um Veto instalado com outra chave precisa ser desinstalado antes.
- **Código de recuperação:** agora é sempre gerado pelo Veto. Digitar um código próprio permitia códigos fracos.
- **`BootReceiver` removido:** só registrava log; o Android religa o serviço de acessibilidade sozinho. O `StartMonitorReceiver`, da quarta rodada, atende só ao monitor por acesso ao uso.
- **`targetSdk` continua 34:** subir para 35 obriga a refazer as margens das telas e só é exigido pela Play Store.

### Segunda rodada (23/12/2026)

- **Docker removido:** nenhum script ou CI dependia dele.
- **Versões:** Gradle 9.4.1, AGP 9.2.1, Kotlin 2.4.21, Compose BOM 2026.09.00. Gradle e AGP são os mesmos do `scanner-inteligente`, para dividir o cache. O Compose parou em 2026.09 porque as versões seguintes exigem o SDK 37.1, que não está instalado. As bibliotecas sem uso saíram.
- **Testes de tela:** cobrem desbloqueio, setup, lista, configurações, giro, trava ao sair e reset. Para confirmar que detectam problemas, dois bugs antigos foram reintroduzidos de propósito, e os testes falharam como esperado.
- **Fora dos testes automáticos:** o serviço de acessibilidade abrindo a tela sobre outro app. Isso foi conferido por roteiro no emulador, com a versão release: bloquear, liberar e vencer o prazo com o app aberto.

### Terceira rodada (23/12/2026)

- **Desbloqueio até sair (padrão):** substitui o prazo de 1 minuto e a regra do achado A9, que interrompia o uso quando o prazo vencia. Sair, ir para Recentes ou apagar a tela volta a exigir a credencial.
- **Prazo opcional:** 5, 15, 30 min, 1, 5, 6 e 12 h. Valores antigos fora da lista viram "ao sair". Mudar a opção encerra as liberações em andamento.
- **Busca no setup:** mesma barra e mesma regra da tela principal. "Selecionar todos" e "Limpar" agem só sobre o que está à mostra.
- **Permissões guiadas:** estado em tempo real, volta automática ao Veto e "Fazer isso depois".
- **Pausar o Veto:** desliga o serviço de acessibilidade de verdade, com a credencial. Religar depende do usuário.
- **Achados na validação:** a volta automática era recusada pelo Android quando tentada antes de o serviço conectar; e, com o app aberto por `adb`, criava uma segunda tela que perdia o PIN digitado. Os dois foram corrigidos.
- **Conferido no emulador (Android 17), com o serviço real:** 75 s de uso sem interrupção, início, Recentes, tela apagada, barra de notificações, pausa e religar.

### Quarta rodada: convivência com bancos (23/12/2026)

**Causa confirmada pelo usuário no moto g17:** o Itaú só funcionou depois de desligar a Acessibilidade do Veto.

| Opção | Conclusão |
|---|---|
| Desligar a Acessibilidade sozinho ao abrir o banco | Desligar é possível (`disableSelf()`). Religar não: exige `WRITE_SECURE_SETTINGS`, que o Android não concede a apps comuns. Os demais apps ficariam sem bloqueio, e o aviso só chega com o banco já aberto. **Não implementado** |
| Lista de apps de banco com aviso | Não muda o que o banco vê e não resolve a recusa. **Não implementada** |
| Detectar pelo Acesso ao uso | A Acessibilidade fica de fato desligada e o bloqueio dos outros apps continua. **Implementado, opcional** |

**Como funciona:** Configurações > Bloquear sem Acessibilidade, com a credencial. A Acessibilidade só é desligada depois de o Acesso ao uso ser concedido. O Veto consulta o registro de uso a cada 0,4 s com a tela acesa e para com ela apagada.

**Medido no emulador (Android 17):** 0,06 a 0,31 s entre abrir o app e decidir bloquear (8 aberturas); 0,6% de um núcleo com a tela acesa e 0% com ela apagada, contando só o processo do Veto.

**Conferido no emulador, com o serviço real:** bloquear, liberar, início, Recentes, tela apagada, notificações, processo encerrado, hora alterada para trás e para frente, permissão revogada, atualização e reinício do aparelho.

**Não medido:** o atraso e a bateria em aparelho real.

### Quinta rodada: fechamento antes do merge (24/12/2026)

**Volta por Recentes sem PIN, no modo sem Acessibilidade (corrigido).** O usuário relatou que voltar por Recentes nem sempre bloqueava.

- **Causa:** não era a frequência da consulta. O Android mantém o app ativo na miniatura e não registra nova abertura na volta. Sem registro, consultar mais rápido não ajudaria. No emulador, voltar pelo gesto passou sem PIN nas 4 tentativas, mesmo após 6 s em Recentes. No moto g17, o registro mostra o mesmo padrão: a tela inicial abre e o app só é "parado" de 3 a 9 s depois.
- **Por que parecia intermitente:** depois que o app é parado, a volta gera registro e o bloqueio funciona.
- **Modo por Acessibilidade:** não tinha o problema.
- **Correção:** o `ForegroundTracker` reconhece a volta quando a tela inicial é pausada com o app ainda ativo. Ele confirma 0,15 s depois, para não confundir com a abertura de outro app.
- **Relação com bancos:** nenhuma. São os mesmos registros já consultados, sem permissão nova.
- **Conferido no emulador, em debug e release:** volta após 0,6, 2 e 6 s, gesto desfeito e, sem alarme falso, abertura de outro app logo após Recentes ou o início. Há 7 testes unitários novos. **Falta conferir no moto g17.**
- **O que continua:** em Recentes, a miniatura pode mostrar o conteúdo. O PIN só aparece ao voltar para o app.

**`gradlew.bat` devolvia erro mesmo quando o build passava (corrigido).** O arquivo não era o oficial e sempre terminava com código 1. O wrapper foi regenerado na mesma versão (9.4.1), e a soma do `gradle-wrapper.jar` confere com a publicada pelo Gradle.

**Assinatura:** o script e a chave fora do repositório foram testados com uma chave descartável, já apagada: criação, repetição, senha errada, chave ausente e recusa do Android ao instalar por cima do debug.

**`.gitignore`:** entraram arquivos locais de assistentes de IA, `.kotlin/`, `.env` e outros formatos de chave. Saiu `datastore/`, que ignoraria código-fonte numa pasta com esse nome. Nenhum segredo foi encontrado nos arquivos versionados.

### Sexta rodada: bancos bloqueados e monitor parado (29/12/2026)

Tudo medido no moto g17 (Android 15), no modo sem Acessibilidade.

| Achado | Resultado |
|---|---|
| Monitor parado de 25/12 14:31 a 26/12 01:06, após `LOW_MEMORY` | Alarme a cada 5 min religa o serviço; a tela principal e uma notificação informam a parada; atalho para a isenção de bateria |
| Banco passa na frente do PIN ao trocar de tela (4 de 4 aberturas) | Continua ocorrendo, mas exposto por 0,17 s em média, contra 0,77 s antes (4 aberturas de cada) |
| PIN conferido durante a troca de app bloqueado | Não libera mais a tela do app novo; erro ainda conta |
| Bloqueio falso ao sair de Recentes | Folga de 150 para 250 ms, com base nos tempos medidos; caso não reproduzido |
| Cartão do Veto em Recentes | **Não corrigido.** Fechar a tela do PIN ao entrar em Recentes, na hora ou 1 s depois, não remove o cartão do launcher da Motorola. Revertido |

O maior ganho nos bancos veio de `resumeWhilePausing`: o Android esperava 0,5 s o banco responder à pausa.

O usuário conferiu no aparelho, com o PIN: acesso aos bancos, digitação durante a piscada, volta por Recentes e avisos da tela principal. Versão 1.1.0.

### Apps de banco

**Caso Itaú (moto g17, Android 15):** o log mostra `com.itau -> Allow(reason=NAO_BLOQUEADO)`, ou seja, o Veto não abriu nada sobre o banco. O erro some ao desinstalar o Veto. No momento da consulta, o aparelho tinha quatro sinais visíveis: acessibilidade ligada, sobreposição permitida, app `DEBUGGABLE` e origem fora de loja. O Play Integrity informa aos bancos justamente apps de fora da Play Store que podem controlar a tela ou sobrepor (`UNKNOWN_CONTROLLING`, `UNKNOWN_OVERLAYS`, `UNKNOWN_INSTALLED`). Qual deles o Itaú usa **não foi confirmado**: o app do banco não informa.


**O que o Veto fazia ou poderia fazer em excesso, e agora não faz:** não lê o conteúdo da tela, recebe só o aviso de troca de janela, não pede a lista completa de apps instalados e não se declara ferramenta de acessibilidade. A tela de bloqueio é uma tela comum, não uma janela sobre o banco.

**O que não tem correção no Veto:** alguns bancos recusam abrir se houver *qualquer* serviço de acessibilidade ligado, permissão de sobreposição ou app instalado fora da loja. É uma proteção deles.

**Alternativa implementada:** "Bloquear sem Acessibilidade", descrita na quarta rodada.

### Limitações que continuam

- Mudar a hora **e** reiniciar o aparelho ainda afeta prazos e esperas.
- No modo sem Acessibilidade, o app bloqueado aparece por um instante antes da tela de bloqueio.
- Em tela dividida ou janela flutuante, um app bloqueado pode ficar visível.
- O Android não permite que um app já venha com Acessibilidade ou Sobreposição ligadas, nem que abra direto a chave do Veto. Só o usuário liga (ou o `adb`, no próprio aparelho).
- Um app bloqueado aberto antes pode aparecer na miniatura de Recentes.
- Quem tem acesso às configurações pode desligar a Acessibilidade.

## 1. Como a auditoria foi feita

Os comandos rodaram numa cópia fora do repositório, com um manifest e recursos **provisórios** escritos para a auditoria. Problemas que dependam do manifest original (permissões, componentes exportados, backup) não puderam ser avaliados.

Cada achado traz o nível de evidência:

- **[E]** reproduzido no emulador (Android API 37)
- **[T]** reproduzido por um teste de sondagem em JVM
- **[C]** encontrado pela leitura do código, não reproduzido

### Resultado dos comandos

| Comando | No repositório | Na cópia, com arquivos provisórios |
|---|---|---|
| `gradlew` (qualquer tarefa) | Falha: `ClassNotFoundException: GradleWrapperMain` | Gradle 8.10.2 instalado à parte |
| `processDebugMainManifest` | Sem o manifest, falha: `AndroidManifest.xml doesn't exist` | OK |
| `assembleDebug` | Não roda | OK, com avisos de API obsoleta |
| `testDebugUnitTest` | Não roda | 95 testes do projeto, 0 falhas |
| Sondagens da auditoria | Não se aplica | 11 de 11 falharam (cada falha confirma um bug) |
| `lintDebug` | Não roda | **Falha: 2 erros**, 28 avisos |
| `assembleRelease` | Não roda | R8 passa; o empacotamento falha: `SigningConfig "release" is missing required property "storeFile"` |
| Testes instrumentados | Não roda | 3 de 3 passam |

Erros do lint: `StateFlowValueCalledInComposition` em `SetupScreen.kt:371` e `:378`. Entre os avisos, os relevantes são 3 `StaticFieldLeak` (A7) e 2 `QueryPermissionsNeeded` (depende do manifest original). O restante é principalmente versão de dependência desatualizada.

O Docker não foi testado, por não estar instalado nesta máquina.

## 2. Fluxos principais

**Telas e navegação**

- `MainActivity`: `PinGateScreen` (se houver trava) → `MainNavHost`, com as rotas `setup`, `main` e `settings`.
- Setup: boas-vindas → permissões → tipo de trava → PIN ou padrão → confirmação → código de recuperação → seleção de apps.
- `LockOverlayActivity`: tela de bloqueio, aberta pelo serviço.

**Bloqueio**

`AppMonitorService` (evento de acessibilidade) → `BlockDecisionEngine.decide()` → `LockOverlayActivity` → `LockOverlayViewModel` → `AppMonitorService.instance.onAppUnlocked()` → janela de liberação em memória e em disco.

**Estado e persistência**

- ViewModels com `StateFlow`; `VetoRepository` sobre `SharedPreferences` (não DataStore, como diz o README).
- Há várias instâncias do repositório: UI, serviço e uma por broadcast.

**Rede:** o app não usa rede nem API. Offline, timeout e resposta inválida não se aplicam. Os equivalentes aqui são JSON local corrompido, permissão revogada, serviço desconectado e entradas vazias.

## 3. Achados por prioridade

### Crítico

**C1. O repositório não compila** [E]
`.gitignore` ignora `*.xml` e `*.jar`. Não estão no git nem na pasta: manifest, `res/` (113 textos usados pelo código, ícones, configuração de acessibilidade) e `gradle-wrapper.jar`. Não encontrei outra cópia em `projetos`, Documentos, Downloads, Desktop ou OneDrive.

**C2. A tela de bloqueio não fecha após o PIN correto** [E]
`LockOverlayScreen` recebe `onDismiss`, mas nunca o chama. O log registra `unlocked for 1 minutes` e a tela continua aberta. O usuário precisa sair e abrir o app de novo.

**C3. O bloqueio é burlado reabrindo o app em menos de 2 segundos** [E]
Abrir o app bloqueado, apertar Voltar e abrir de novo: o debounce (`AppMonitorService.kt`, `checkAndBlockApp`) ignora a segunda abertura. Como `lastPackageName` já foi atualizado, nada é reavaliado e o app fica aberto sem PIN.

**C4. Setup interrompido descarta o PIN ou prende o usuário** [T]
A etapa é salva em disco, mas a trava, o PIN e o código não são. Se o processo morrer no meio:
- em `ENTER_PIN`: o usuário conclui o setup, mas é salvo `lockType=NONE` e `isSetupComplete=false`, sem aviso;
- em `CONFIRM_PIN`: PIN vazio é aceito (vazio = vazio);
- em `SELECT_APPS`: a lista de apps não é carregada e Voltar não funciona. Sem apps já escolhidos, não há saída sem limpar os dados.

**C5. O onboarding trava na etapa de permissões** [E]
Ao voltar das configurações com as duas permissões concedidas, os itens seguem como pendentes e "Avançar" fica desabilitado. `PermissionsScreen` só lê o estado ao entrar, sem observar `ON_RESUME`.

### Alto

**A1. O setup aceita PIN que depois não pode ser digitado** [T]
O setup só valida o tamanho e aceita, por exemplo, `12.-`. A tela de bloqueio só aceita dígitos. O usuário fica dependente do código de recuperação.

**A2. Código de recuperação sem limite de tentativas** [T]
Doze erros seguidos não geram espera, nem na trava do Veto nem na tela de bloqueio. Isso pesa mais porque as Configurações aceitam códigos fracos, como `aaaaaaaa`.

**A3. PIN correto não zera as falhas na tela de bloqueio** [T]
`LockOverlayViewModel.onSubmit` não chama `resetFailedAttempts()`. Erros antigos se acumulam até a espera de 30 minutos.

**A4. Apps bloqueados sem trava configurada não abrem mais** [T]
Com `lockType=NONE` (permitido nas Configurações e causado por C4), "Continuar" conta como tentativa errada e leva à espera progressiva.

**A5. Discador bloqueável** [T]
A lista protegida tem `com.android.phone`, mas não os discadores (`com.google.android.dialer`, Samsung, AOSP). O README promete nunca bloquear Telefone/SOS. O correto é consultar o discador padrão do sistema.

**A6. Escritas concorrentes se perdem** [T]
Todas as gravações leem, modificam e regravam o mesmo JSON sem trava: de 200 bloqueios simultâneos, só 9 foram salvos. Agravante [C]: as gravações rodam em `Dispatchers.IO`, e o Android entrega o listener depois, na thread principal. Logo, os flows ficam desatualizados por um instante, ao contrário do que diz o comentário no código. O `FakeSharedPreferences` notifica na hora e esconde isso dos testes.

**A7. Vazamento da Activity** [C + lint]
`MainActivity` passa `this` e um `permissionChecker` ligado a ela para ViewModels que sobrevivem à rotação. Além da memória, os botões de permissão passam a usar uma Activity destruída.

**A8. O Veto não volta a pedir PIN após ir ao segundo plano** [E]
Depois de desbloqueado uma vez, reabrir pelo ícone entra direto enquanto o processo existir. Quem pegar o aparelho pode desbloquear tudo.

**A9. O prazo de liberação não é aplicado com o app aberto** [E]
Com prazo de 60 s, o app seguiu aberto após 62 s. A decisão só ocorre na troca de app.

**A10. "Resetar app" deixa estado inconsistente** [C]
- `SetupViewModel.isSetupComplete` continua `true` e o app não volta ao setup.
- No Android 8 a 10, `clear()` não avisa o listener com chave nula, então a configuração antiga segue em memória.
- As liberações em memória no serviço não são apagadas.

**A11. Padrão desenhado errado não pode ser corrigido no setup** [C]
`PatternGrid` só acrescenta pontos e a tela do setup não tem "Limpar". Se a confirmação não bater, o erro permanece, inclusive ao voltar.

**A12. Dados corrompidos desligam a proteção em silêncio** [C, com parte em T]
JSON inválido vira configuração padrão, sem aviso, e a próxima gravação apaga o original. Um `lockType` desconhecido derruba o repositório com exceção [T].

### Médio

**M1. Rotação e pilha de navegação** [E]
Girar o aparelho em Configurações leva à tela principal, e o botão Voltar percorre telas repetidas. O `LaunchedEffect(isSetupComplete)` navega para `main` a cada recriação.

**M2. Remoção de apps desinstalados é frágil** [C]
`PackageChangeReceiver` não verifica `EXTRA_REPLACING`: se receber o evento, uma simples atualização desbloqueia o app. Por outro lado, o Android 8+ restringe esse broadcast no manifest, e o código nunca registra o receiver. Também falta `goAsync()`.

**M3. PBKDF2 na thread principal** [C]
Verificar PIN (100 mil iterações) e concluir o setup rodam em `Dispatchers.Main`, com risco de engasgo em aparelhos lentos.

**M4. Espera e liberação usam o relógio do sistema** [C]
Adiantar a hora encerra a espera por tentativas; atrasar prolonga a liberação.

**M5. Dados sensíveis expostos na tela e na área de transferência** [C]
`MainActivity` não usa `FLAG_SECURE`, embora mostre PIN e código de recuperação. O código é copiado sem ser marcado como sensível.

**M6. Trocar a trava não pede a atual** [C]
`updatePin` recebe `currentPin` e o ignora (função sem uso). Somado a A8, permite trocar o PIN de um Veto já aberto.

**M7. A lista mostra apps que nunca serão bloqueados** [C]
Configurações e o próprio Veto aparecem como "bloqueados", mas o motor sempre os libera.

**M8. Liberação perdida sem aviso** [C]
Se `AppMonitorService.instance` for nulo, o PIN correto não libera nada e nenhum erro aparece.

**M9. Traçado rápido do padrão pode perder ou repetir pontos** [C]
O toque usa a lista da última composição. Vários eventos entre composições partem de um estado antigo.

**M10. Configuração de build e Docker** [C]
`org.gradle.java.home` aponta para um caminho do Windows, o que afeta os containers Linux. A imagem também não instala o SDK do Android. O release sem `keystore.properties` só falha no final, com mensagem pouco clara.

### Baixo

- **B1.** Os 2 erros de lint em `SetupScreen.kt:371` e `:378`. Simples de corrigir, mas reprovam o lint. [lint]
- **B2.** `DEBUG_LOGS = true` fixo: o release registra no logcat os apps que a pessoa abre. [C]
- **B3.** A lista de apps só carrega uma vez; `refreshApps()` nunca é chamado. [C]
- **B4.** Código sem uso: `updatePin`, `updatePattern`, `generateRecoveryCode` das Configurações, diálogo de verificar código, `pruneUnlockWindows`. [C]
- **B5.** Slider de duração com `steps = 29`; para passos de 1 minuto entre 1 e 30, o certo é 28. [C]
- **B6.** Duplicação: política de espera em 2 ViewModels, carga de apps e ícones em 2, checagem de acessibilidade em 2. [C]
- **B7.** Documentação: README cita DataStore. O `CLAUDE.md` repete a afirmação errada de que o listener dispara antes de a gravação retornar (ver A6). [C]
- **B8.** Dependências e `targetSdk` desatualizados. [lint]

**Segredos:** uma busca por senhas, chaves e tokens no histórico do git não encontrou nada. O keystore está no `.gitignore`.

## 4. Lacunas de testes

Os testes atuais cobrem bem o motor de decisão, os hashes e o caminho feliz dos ViewModels. Não há testes de `AppMonitorService`, `SettingsViewModel`, receivers, navegação ou telas. Os 3 testes instrumentados quase não verificam comportamento; o de overlay não tem nenhuma asserção.

| Fluxo | Caminho feliz | Borda | Erro | Tipo |
|---|---|---|---|---|
| Tela de bloqueio | PIN, padrão e código corretos fecham a tela | trava `NONE`; acerto após 4 erros; rotação | espera em 5, 6, 7, 8 e 9+; código errado repetido | Unitário + UI Compose |
| Serviço | app bloqueado abre a tela | reabrir em menos de 2 s; prazo vence com app aberto; teclado e systemui | sem overlay; exceção do repositório; serviço nulo | Unitário (após extrair a lógica) + E2E |
| Setup | PIN e padrão completos | retomada em **cada** etapa; voltar; refazer padrão | PIN não numérico ou vazio; falha ao listar apps | Unitário + UI Compose |
| Permissões | conceder e voltar habilita "Avançar" | só uma concedida; revogada depois | tela do sistema inexistente | UI Compose + E2E |
| Repositório | ida e volta de todos os campos | escritas concorrentes; listener atrasado; duas instâncias | JSON inválido; `lockType` desconhecido | Unitário |
| Configurações | trocar trava, prazo e código | limites 1 e 60; `NONE` com apps bloqueados | PIN inválido; código fraco | Unitário |
| Reset | volta ao setup | com liberação ativa; Android 8 a 10 | falha ao gravar | Unitário + instrumentado |
| Receivers | desinstalar remove da lista | atualização **não** remove | intent sem pacote | Unitário |
| Trava do Veto | PIN abre | segundo plano; rotação | espera persistida após reinício | Unitário + E2E |

O fake de preferências precisa ganhar um modo que entregue o listener com atraso, como o Android real.

E2E mínimos no emulador: (1) setup completo; (2) bloquear, desbloquear e expirar; (3) tentativa de burla; (4) reinício do aparelho; (5) reset.

## 5. Lotes de correção

Em cada lote, primeiro entra o teste que falha, depois a correção. Um commit por lote, com build, testes e lint ao final.

| Lote | Conteúdo | Risco |
|---|---|---|
| **1. Voltar a compilar** | C1 e B1: ajustar `.gitignore`; restaurar wrapper, manifest e recursos; corrigir os 2 erros de lint | Baixo, não muda regras. **Depende da decisão abaixo** |
| **2. Tela de bloqueio** | C2, A3, A4, M8 | Baixo, mudança pequena e isolada |
| **3. Setup** | C4, C5, A1, A11 | Médio, várias etapas |
| **4. Persistência** | A6, A12, A10 | Médio, base para os próximos |
| **5. Serviço de bloqueio** | C3, A9, A5, M7, M2 | Alto, exige teste no emulador |
| **6. Segurança do acesso** | A2, A8, M5, M6, M3, M4, B2 | Médio |
| **7. Ciclo de vida e navegação** | A7, M1, M9, B3 | Médio |
| **8. Cobertura restante** | UI Compose, E2E e casos da seção 4 ainda em aberto | Baixo |
| **9. Limpeza** | M10, B4 a B8 | Baixo |

O Lote 4 vem antes do 5 e do 6 porque ambos gravam no repositório. C3 é crítico, mas mexe no componente mais sensível, por isso espera a base estável. Se a prioridade for fechar a burla logo, ele pode ser antecipado para depois do Lote 2.

### Decisão necessária para o Lote 1

Existe outra cópia do manifest e da pasta `res/` (outro PC, backup, Android Studio)?

- **Sim:** recuperar é o melhor caminho, pois preserva textos, ícones e permissões originais.
- **Não:** recrio tudo a partir do código. Os textos e o ícone serão novos e precisarão da sua revisão.
