<p align="center">
  <img src=".github/assets/creatingj-mascot.png" alt="Mascote CreatingJ" width="220" />
</p>

<h1 align="center">CreatingJ Mobile — Kotlin Multiplatform</h1>

<p align="center">
  <strong>Não existe limite para sua imaginação.</strong>
</p>

<p align="center">
  Aplicativo oficial da plataforma <strong>CreatingJ</strong> em <strong>Kotlin Multiplatform + Compose Multiplatform</strong> (Android e base compartilhada iOS) para conversar com a IA no celular e controlar tarefas remotas do <code>creatingj-agent</code> no seu computador.
</p>

---

## Sumário

- [Visão geral](#visão-geral)
- [Arquitetura KMP](#arquitetura-kmp)
- [Build e testes](#build-e-testes)
- [Segurança por padrão](#segurança-por-padrão)
- [Autor](#autor)

---

## Visão geral

O **CreatingJ Mobile** conecta-se exclusivamente ao `creatingj-backend` (`/api/v1`). Mesmo sem computador ligado, o chat de IA funciona diretamente no celular; quando o runner local (`creatingj-agent`) está online e pareado, você pode disparar tarefas remotas, acompanhar a timeline e aprovar/recusar ferramentas críticas com contexto, diff e prazo.

---

## Arquitetura KMP

```text
creatingj-mobile/
├── shared/
│   └── src/
│       ├── commonMain/   # Domínio, cliente API v1 (Ktor), SSE, redator e UI Compose
│       ├── androidMain/  # KeyStore AES-256-GCM + Custom Tabs PKCE
│       ├── iosMain/      # Keychain + UIApplication + MainViewController
│       └── commonTest/   # Testes unitários multiplataforma (Ktor MockEngine)
├── androidApp/           # Aplicativo Android (API 26+, targetSdk 35, deep link PKCE)
├── iosApp/               # Wrapper SwiftUI para build em runner macOS
└── Jenkinsfile
```

---

## Build e testes

Requer **JDK 21** e **Android SDK 35** (`ANDROID_HOME`):

```bash
./gradlew :shared:testDebugUnitTest
./gradlew :androidApp:assembleDebug
```

No Windows (PowerShell):

```powershell
.\gradlew.bat :shared:testDebugUnitTest
.\gradlew.bat :androidApp:assembleDebug
```

---

## Segurança por padrão

- **Zero chave de provedor no app:** nenhuma API key de IA (`STAC_API_KEY`, `CRJ_API_KEY`, etc.) é embutida no APK/IPA.
- **Armazenamento seguro nativo:** tokens de sessão criptografados via Android KeyStore (AES-256-GCM) e iOS Keychain — nunca em plaintext.
- **TLS estrito:** HTTP sem TLS é bloqueado para servidores remotos (permitido apenas em loopback local/emulador `localhost`, `127.0.0.1`, `10.0.2.2`).

---

## Autor

Criado por **João Vitor Prestes Grando** ([@jvpgjava](https://github.com/jvpgjava)).
