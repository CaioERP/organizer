# Personal Organizer: guia para agentes

App Android nativo e 100% offline: check-in de hábitos, "segundo cérebro" (notas, links, tarefas, lembretes, listas, Acertos), progresso e widgets. Visão completa no `README.md`.

## Stack
- Kotlin + Coroutines, Jetpack Compose (Material 3) + Navigation Compose, Jetpack Glance (widgets).
- Room + DataStore Preferences. Injeção de dependências manual em `AppContainer` (sem Hilt/Koin).
- Testes: JUnit4 + Robolectric + Roborazzi (screenshots sem emulador).
- JDK 21, `minSdk 26`, `targetSdk 37`.

## Comandos
| Para | Comando |
|---|---|
| Build + testes unitários | `./gradlew assembleDebug testDebugUnitTest` |
| Só testes | `./gradlew testDebugUnitTest` |
| Um teste | `./gradlew testDebugUnitTest --tests "com.personalorganizer.<Classe>"` |
| Regenerar screenshots | `./gradlew recordRoborazziDebug -Pscreenshots` |

No Windows, `./gradlew` funciona no Git Bash; no PowerShell use `.\gradlew.bat`. Antes de declarar uma tarefa pronta, rode `./gradlew assembleDebug testDebugUnitTest` e relate o resultado.

## Regras do projeto
- **Offline por princípio:** sem conta, servidor, analytics ou telemetria. Os únicos acessos à rede permitidos são a verificação de versões no GitHub Releases e a busca do título ao salvar um link. Não adicione outras dependências de rede.
- O banco Room está na versão 2 (migrações em `data/db/Migrations.kt`) e o schema é exportado em `app/schemas/`. Como o app já foi publicado, qualquer mudança de schema exige subir a versão, escrever uma `Migration` e um teste de migração. Nunca use `fallbackToDestructiveMigration`: os dados do usuário só existem no aparelho.
- Release: tags `vX.Y.Z` disparam `.github/workflows/release.yml`. O passo a passo está em `docs/release.md`. Não crie tags nem releases sem confirmação do usuário.
- Segredos: `release-keystore/` (keystore e credenciais), `*.jks` e `local.properties` nunca vão para o git e nunca aparecem em output ou no chat. Só use a keystore quando o usuário pedir uma operação de release ou de assinatura.
- Planos e specs ficam em `docs/superpowers/plans/` e `docs/superpowers/specs/`.
- Commits no padrão Conventional Commits em inglês (`feat:`, `fix:`, `docs:`, `test:`, `chore:`, `ci:`).
