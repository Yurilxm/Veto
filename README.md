# Veto - Bloqueador de Apps

Um aplicativo Android simples, de uso pessoal, para bloquear outros aplicativos instalados. Sem login, sem backend, sem internet: tudo local.

## Funcionalidades

- **Configuração inicial**: PIN numérico (4-8 dígitos) ou padrão de desenho com confirmação
- **Código de recuperação**: Gerado aleatoriamente, mostrado uma única vez
- **Lista de apps**: Duas abas (Não bloqueados / Bloqueados) com busca e ícones
- **Tela de bloqueio (overlay)**: Ao abrir app bloqueado, pede PIN/padrão em tela cheia
- **Liberação temporária**: App desbloqueado por tempo configurável (padrão: 1 minuto)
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

2. Configure `signingConfig` no `app/build.gradle.kts` ou use Build > Generate Signed Bundle/APK no Android Studio.

3. Gere o APK:
```bash
./gradlew assembleRelease
```

## Conceder Permissões

Ao abrir o app pela primeira vez:

1. **Configuração Inicial**: Defina PIN/padrão e anote o código de recuperação
2. **Acessibilidade**: Vá em Configurações > Acessibilidade > Veto > Ative
3. **Exibição sobre outros apps**: Configurações > Apps > Acesso especial > Exibir sobre outros apps > Veto > Permitir
4. **Otimização de bateria**: Configurações > Bateria > Otimização de bateria > Veto > Não otimizar
5. **Administrador do dispositivo (opcional)**: Configurações > Segurança > Administradores do dispositivo > Veto > Ativar

## Arquitetura

```
com.veto.app/
├── data/
│   └── VetoRepository.kt          # DataStore para persistência
├── model/
│   └── AppInfo.kt                 # Modelos de dados
├── receiver/
│   ├── BootReceiver.kt            # Inicia serviço no boot
│   ├── PackageChangeReceiver.kt   # Remove apps desinstalados da lista
│   └── DeviceAdminReceiver.kt     # Admin do dispositivo
├── service/
│   └── AppMonitorService.kt       # AccessibilityService para detectar apps
├── ui/
│   ├── MainActivity.kt            # Activity principal com navegação
│   ├── LockOverlayActivity.kt     # Tela de bloqueio fullscreen
│   ├── SetupScreen.kt             # Configuração inicial
│   ├── MainScreen.kt              # Lista de apps
│   ├── LockOverlayScreen.kt       # Tela de PIN/padrão
│   ├── SettingsScreen.kt          # Configurações
│   ├── SetupViewModel.kt
│   ├── MainViewModel.kt
│   ├── LockOverlayViewModel.kt
│   ├── SettingsViewModel.kt
│   └── theme/                     # Tema Material 3
└── util/
    └── SecurityUtils.kt           # Hash PBKDF2, código de recuperação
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
6. **Apps de sistema**: Não bloqueia apps essenciais (telefone, configurações, etc.)

## Testes

```bash
# Testes unitários
./gradlew test

# Testes instrumentados (precisa de dispositivo/emulador)
./gradlew connectedAndroidTest
```

## Licença

Uso pessoal. Código aberto para fins educacionais.