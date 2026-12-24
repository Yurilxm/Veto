# Veto - Bloqueador de Apps

Um aplicativo Android simples, de uso pessoal, para bloquear outros aplicativos instalados. Sem login, sem backend, sem internet: tudo local.

## Funcionalidades

- **Configuração inicial**: PIN numérico (4-8 dígitos) ou padrão de desenho com confirmação
- **Código de recuperação**: Gerado aleatoriamente, mostrado uma única vez
- **Lista de apps**: Duas abas (Livres / Bloqueados) com busca e ícones
- **Tela de bloqueio**: Ao abrir app bloqueado, pede PIN/padrão em tela cheia
- **Uso sem interrupção**: o app liberado só volta a pedir o PIN depois que você sai dele (outro app, tela inicial, Recentes ou tela apagada)
- **Prazo opcional**: 5, 15 ou 30 min, 1, 5, 6 ou 12 h para sair e voltar sem o PIN, contando do desbloqueio
- **Bloqueio sem Acessibilidade (opcional)**: usa o Acesso ao uso, para conviver com apps de banco
- **Pausar o Veto**: desliga a Acessibilidade pelas Configurações, com o PIN
- **Configurações**: Trocar PIN/padrão, tempo de liberação, código de recuperação, permissões
- **Segurança**: Hash com salt (PBKDF2), bloqueio progressivo após 5 tentativas
- **Device Admin (opcional)**: Dificulta desinstalação sem senha

## Requisitos

- Android 8.0 (API 26) ou superior
- Permissão de Acessibilidade
- Permissão de Exibição sobre outros apps
- Isenção de otimização de bateria (recomendado)

## Como Rodar

### 1. Clonar e Abrir no Android Studio

```bash
cd projetos/Veto
```

Abra o projeto no Android Studio (File > Open > selecione a pasta Veto).

### 2. Sincronizar Gradle

Aguarde a sincronização do Gradle completar. Se houver erros, tente:
- File > Invalidate Caches / Restart
- Build > Clean Project
- Build > Rebuild Project

### 3. Executar no Dispositivo/Emulador

Conecte um dispositivo Android com USB Debugging ativado ou crie um emulador (API 26+).

Clique em **Run** (▶️) ou pressione `Shift+F10`.

## Gerar APK

### APK de Debug
```bash
./gradlew assembleDebug
```
O APK estará em `app/build/outputs/apk/debug/app-debug.apk`

### APK de Release (assinado)
1. Crie um keystore:
```bash
keytool -genkey -v -keystore veto-release.keystore -alias veto -keyalg RSA -keysize 2048 -validity 10000
```

2. Crie `keystore.properties` na raiz (fica fora do git) com `storeFile`, `keyAlias`, `storePassword` e `keyPassword`. As senhas também podem vir de `VETO_STORE_PASSWORD` e `VETO_KEY_PASSWORD`.

3. Gere o APK:
```bash
./gradlew assembleRelease
```

## Conceder Permissões

Ao abrir o app pela primeira vez:

1. **Acessibilidade**: Configurações > Acessibilidade > Veto > Ative
2. **Sobrepor a outros apps**: Configurações > Apps > Acesso especial > Sobrepor a outros apps > Veto > Permitir
3. **PIN ou padrão**: defina e anote o código de recuperação
4. **Otimização de bateria**: Configurações > Bateria > Otimização de bateria > Veto > Não otimizar
5. **Administrador do dispositivo (opcional)**: Configurações > Segurança > Administradores do dispositivo > Veto > Ativar

No Android 13+, um APK instalado fora da loja pode ter a Acessibilidade bloqueada como "configuração restrita". Abra Informações do app > três pontos > Permitir configurações restritas.

## Arquitetura

```
com.veto.app/
├── data/        # VetoRepository: SharedPreferences com JSON
├── domain/      # Regras puras: BlockMonitor, BlockDecisionEngine, LockoutPolicy
├── model/       # Modelos de dados
├── receiver/    # Apps desinstalados e administrador do dispositivo
├── service/     # AppMonitorService (acessibilidade) e UsageMonitorService (acesso ao uso)
├── ui/          # Telas e ViewModels; component/ e theme/
└── util/        # Hash, relógio, permissões, lista de apps
```

## Segurança

- **PIN/Padrão**: Hash PBKDF2-HMAC-SHA256 com 100.000 iterações + salt único
- **Código de recuperação**: Mesmo esquema de hash
- **Tentativas incorretas**:
  - 5ª tentativa: 30 segundos
  - 6ª tentativa: 1 minuto
  - 7ª tentativa: 5 minutos
  - 8ª tentativa: 15 minutos
  - 9ª+: 30 minutos
- **Nunca armazena em texto puro**
- **Não bloqueia**: Telefone/SOS, Configurações, próprio app

## Limitações Conhecidas

1. **AccessibilityService**: Pode ser desativado pelo usuário nas configurações
2. **Overlay permission**: Pode ser revogada nas configurações
3. **Battery optimization**: Alguns OEMs matam serviços em segundo plano agressivamente
4. **Device Admin**: Depreciado no Android 10+, removido no Android 14+ (use apenas se necessário)
5. **Não impede**: Desinstalação via ADB, reset de fábrica, boot em safe mode
6. **Apps de banco**: alguns recusam abrir com um serviço de acessibilidade ligado. É uma decisão do banco. Use Configurações > Bloquear sem Acessibilidade: o bloqueio continua, mas o app pode aparecer por até 1 segundo antes da tela de PIN
7. **Hora do aparelho**: mudar a hora não afeta prazos, exceto se o aparelho for reiniciado em seguida
8. **Tela dividida e janela flutuante**: um app bloqueado pode ficar visível sem ser o app em uso
9. **Apps de sistema**: Não bloqueia apps essenciais (telefone, configurações, etc.)

## Testes

```bash
# Testes unitários
./gradlew testDebugUnitTest

# Testes de tela: use um EMULADOR. Eles desinstalam o Veto ao terminar.
ANDROID_SERIAL=emulator-5554 ./gradlew connectedDebugAndroidTest
```

No PowerShell, defina antes: `$env:ANDROID_SERIAL = "emulator-5554"`.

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