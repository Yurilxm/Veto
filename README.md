# Veto: bloqueador de apps

App Android de uso pessoal que pede PIN ou padrão para abrir os apps que você escolher. Tudo fica no aparelho: sem login, sem servidor e sem permissão de internet.

Kotlin e Jetpack Compose, Android 8.0 (API 26) ou superior.

## O que ele faz

- Bloqueia apps com PIN (4 a 8 dígitos) ou padrão, com código de recuperação
- Lista de apps com busca por nome ou pacote, no setup e na tela principal
- Dois modos de detecção: por Acessibilidade ou por Acesso ao uso
- Espera progressiva depois de 5 tentativas erradas
- Administrador do dispositivo, opcional, para dificultar a desinstalação

## Modos de bloqueio

O Android não avisa um app comum quando outro é aberto. O Veto tem duas formas de descobrir, e as duas usam a permissão **Sobrepor a outros apps** para mostrar a tela de bloqueio.

| | Acessibilidade (padrão) | Bloquear sem Acessibilidade |
|---|---|---|
| Como detecta | O sistema avisa a cada troca de tela | O Veto consulta o registro de uso (`UsageStatsManager`) a cada 0,4 s (0,1 s logo após bloquear) |
| Permissão | Acessibilidade | Acesso ao uso |
| Rapidez | Imediata | O app pode aparecer por até cerca de 1 s |
| Bateria | Não consulta nada | Consulta só com a tela acesa |
| Apps de banco | Alguns recusam abrir | Não há serviço de acessibilidade ligado |

Para trocar: **Configurações > Bloquear sem Acessibilidade**. O Veto só desliga a Acessibilidade depois que o Acesso ao uso estiver concedido. Para voltar, ligue a Acessibilidade: com as duas permissões, ela tem prioridade.

### Apps de banco

Alguns bancos recusam o acesso enquanto houver um serviço de acessibilidade de outro app ligado, mesmo sem o banco estar bloqueado. Num moto g17 com Android 15, o Itaú só funcionou com a Acessibilidade do Veto desligada.

Nesse caso, use **Bloquear sem Acessibilidade**. A alternativa é **Pausar o Veto**, que deixa todos os apps sem bloqueio até você religar.

O Veto não se esconde do banco. O app do banco ainda pode levar em conta a sobreposição ou a instalação fora da loja, e cada banco decide o que aceita.

## Regras de desbloqueio

Depois do PIN, o app fica livre **enquanto você o usa**, sem limite de tempo. Sair é abrir outro app, ir para a tela inicial ou Recentes, abrir o Veto ou apagar a tela.

Em **Configurações > Pedir de novo** você escolhe o que acontece na volta:

- **Ao sair do app** (padrão): pede o PIN sempre
- **5, 15 ou 30 min, 1, 5, 6 ou 12 h**: dá para sair e voltar sem o PIN até o prazo acabar, contando do desbloqueio. O fim do prazo não interrompe quem está usando

| Tentativa errada | Espera |
|---|---|
| 5ª | 30 s |
| 6ª | 1 min |
| 7ª | 5 min |
| 8ª | 15 min |
| 9ª em diante | 30 min |

O Veto nunca bloqueia o telefone, as Configurações, a tela inicial, o teclado nem ele mesmo.

## Preparar o computador

- JDK 17, com `JAVA_HOME` apontando para ele
- Android SDK com a plataforma 37
- O Gradle vem com o projeto (`gradlew`)

Os comandos abaixo são para o PowerShell, na pasta do projeto. No Linux ou macOS, use `./gradlew`.

## APK de debug, para desenvolver

```powershell
.\gradlew.bat :app:assembleDebug
```

Sai em `app/build/outputs/apk/debug/app-debug.apk`. Para instalar pelo cabo, ative **Opções do desenvolvedor > Depuração USB** no celular, conecte e aceite o aviso:

```powershell
$adb = "C:\Android\Sdk\platform-tools\adb.exe"
& $adb devices
& $adb -s SERIAL install -r app\build\outputs\apk\debug\app-debug.apk
& $adb -s SERIAL shell am start -n com.veto.app/.ui.MainActivity
```

Troque `SERIAL` pelo número que `devices` mostrar. O `-r` mantém o PIN e a lista de apps.

## APK de release, para outros celulares

```powershell
powershell -ExecutionPolicy Bypass -File scripts\gerar-release.ps1
```

Na primeira vez, o script cria a chave de assinatura em `%USERPROFILE%\.veto`, fora do repositório. A senha é pedida no terminal e não é salva. Depois ele gera `app/build/outputs/apk/release/app-release.apk`.

**Faça uma cópia da pasta `.veto` e guarde a senha.** Sem as duas, não dá para atualizar o Veto já instalado: só desinstalando, o que apaga o PIN e a lista de apps.

<details>
<summary>Usar uma chave que você já tem</summary>

Crie `%USERPROFILE%\.veto\keystore.properties` (ou `keystore.properties` na raiz, que o git ignora):

```properties
storeFile=C:/caminho/minha-chave.jks
keyAlias=meu-alias
```

Use barras normais no caminho. Depois:

```powershell
$env:VETO_STORE_PASSWORD = (New-Object System.Net.NetworkCredential("", (Read-Host "Senha" -AsSecureString))).Password
.\gradlew.bat :app:assembleRelease
Remove-Item Env:VETO_STORE_PASSWORD
```

Se a chave tiver senha própria, defina também `VETO_KEY_PASSWORD`. A variável `VETO_KEYSTORE_PROPERTIES` aponta para um arquivo em outro lugar.
</details>

### Instalar sem cabo

1. Envie o `app-release.apk` ao celular pelo Google Drive, e-mail ou outro meio de confiança.
2. Se houver um Veto de **debug** no aparelho, desinstale antes. As assinaturas são diferentes, e o Android recusa a troca. Se o administrador do dispositivo estiver ligado, desligue-o primeiro. Desinstalar apaga o PIN e a lista de apps.
3. Toque no arquivo. O Android pede para permitir a instalação por aquele app (Drive, Arquivos...). Permita, volte e instale. Depois, retire essa permissão.
4. O Play Protect pode avisar que não conhece o app. Confira se o arquivo é o seu antes de seguir.
5. Abra o Veto e siga o setup. Se o Android mostrar "Configuração restrita", vá a Informações do app > três pontos > **Permitir configurações restritas** e tente de novo.
6. Em Configurações > Otimização de bateria, deixe o Veto sem restrição.
7. Anote o código de recuperação.

Para atualizar, gere outro APK **com a mesma chave** e instale por cima.

## Limitações conhecidas

- **Permissões:** o Android não deixa um app vir com Acessibilidade, Acesso ao uso ou Sobreposição ligados. Só o usuário liga, e pode desligar a qualquer momento.
- **Bancos e Play Integrity:** o Play Integrity do Google pode informar aos bancos que há apps de fora da Play Store capazes de controlar a tela ou sobrepor outros apps. O Veto não contorna isso.
- **Instalação fora da loja:** a verificação de desenvolvedores do Google já vale no Brasil para as lojas participantes e deve valer para todas as instalações em 2027. A partir daí, instalar **ou atualizar** o Veto sem cabo exigirá registrar o app (há conta gratuita para até 50 aparelhos) ou ativar o fluxo avançado no celular, com espera de 24 h. Pelo `adb` nada muda. [Detalhes](https://developer.android.com/developer-verification/guides/faq)
- **Bateria:** alguns fabricantes encerram serviços em segundo plano. Afeta mais o modo sem Acessibilidade.
- **Recentes:** a miniatura pode mostrar o conteúdo do app bloqueado. O PIN só é pedido ao voltar para ele. Indo a Recentes direto da tela do PIN, aparece também um cartão do Veto.
- **Bancos bloqueados:** ao abrir, eles trocam de tela sozinhos e aparecem por um instante na frente do PIN.
- **Tela dividida e janela flutuante:** um app bloqueado pode ficar visível sem ser o app em uso.
- **Hora do aparelho:** mudar a hora não afeta prazos, a não ser que o aparelho seja reiniciado em seguida.
- **O que ele não impede:** desinstalar pelo `adb`, restaurar o aparelho ou usar o modo de segurança.
- **Aparelhos testados:** emulador com Android 17 e uso manual num moto g17 com Android 15.

## Segurança

- PIN, padrão e código de recuperação são guardados só como hash PBKDF2-HMAC-SHA256, com 100.000 iterações e salt próprio
- O Veto não lê o conteúdo da tela nem faz backup dos dados
- As telas do Veto não aparecem em capturas nem em Recentes

## Testes

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug

# Testes de tela: só em EMULADOR. Eles desinstalam o Veto ao terminar.
$env:ANDROID_SERIAL = "emulator-5554"
.\gradlew.bat :app:connectedDebugAndroidTest
```

## Estrutura

```
app/src/main/java/com/veto/app/
├── data/        # VetoRepository: SharedPreferences com JSON
├── domain/      # Regras sem Android: BlockMonitor, BlockDecisionEngine, ForegroundTracker, LockoutPolicy
├── model/       # Modelos de dados
├── receiver/    # Apps instalados e removidos, início do aparelho, administrador do dispositivo
├── service/     # AppMonitorService (Acessibilidade), UsageMonitorService (Acesso ao uso), BlockHost (parte comum)
├── ui/          # Telas e ViewModels
└── util/        # Hash, relógio, permissões, lista de apps
scripts/         # gerar-release.ps1
```

`AUDITORIA.md` traz os problemas encontrados, o que foi corrigido e o que falta. `CLAUDE.md` explica as decisões de arquitetura.

## Trocar o ícone

Arquivos em `app/src/main/res/`:

| Arquivo | O que é |
|---|---|
| `drawable/ic_launcher_foreground.xml` | O desenho (cadeado com V) |
| `drawable/ic_launcher_background.xml` | O fundo |
| `drawable/ic_launcher_monochrome.xml` | Versão de uma cor (ícones temáticos, Android 13+) |
| `drawable/ic_notification.xml` | Ícone da notificação: só branco e transparente |
| `mipmap-anydpi/ic_launcher.xml` | Junta os três primeiros; não precisa mudar |

Para usar uma imagem pronta, apague o `.xml` e salve um PNG com o mesmo nome em `drawable-xxxhdpi/` (por exemplo, `drawable-xxxhdpi/ic_launcher_foreground.png`). Tamanho: 432×432 px, fundo transparente, com o desenho dentro do círculo central de 264 px. Não deixe o `.xml` e o `.png` juntos: o Android pode escolher o errado.

## Espaço em disco (`~/.gradle`)

- Mantenha a mesma versão do Gradle em todos os projetos Android: cada versão cria um cache próprio de 1 GB ou mais.
- O Gradle já apaga sozinho o que não usa (7 dias para o que ele gera, 30 para o que baixa), mas uma versão antiga não limpa o cache de uma mais nova.
- Ao aposentar uma versão, rode `./gradlew --stop` e apague `~/.gradle/caches/<versão>` e `~/.gradle/wrapper/dists/gradle-<versão>-bin`. Tudo é recriado se for preciso.

## Licença

Uso pessoal. Código aberto para fins educacionais.
