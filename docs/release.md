# Guia de Release — Personal Organizer

Este guia explica como preparar a chave de assinatura, configurar o repositório no GitHub e publicar novas versões do app.

## 1. Gerar a chave de assinatura (apenas uma vez)

O Android exige que todas as atualizações de um aplicativo sejam assinadas com a **mesma chave**. Gere o arquivo `release.jks` em uma pasta segura fora do repositório (ou dentro de `release-keystore/`, que está no `.gitignore`):

```bash
keytool -genkeypair -v \
  -keystore release.jks \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -alias organizer
```

O `keytool` vai pedir:
- a **senha da keystore** (`KEYSTORE_PASSWORD`);
- dados do certificado (nome, cidade, etc. — podem ser preenchidos livremente);
- a **senha da chave** (`KEY_PASSWORD`; pressione Enter se quiser usar a mesma senha da keystore).

> **ATENÇÃO — FAÇA BACKUP DA CHAVE FORA DO GITHUB!**
>
> Guarde uma cópia do arquivo `release.jks`, do alias (`organizer`) e das senhas em um local seguro **fora do GitHub** (por exemplo, um gerenciador de senhas, pendrive criptografado ou nuvem privada criptografada).
>
> - Os *Secrets* do GitHub **não podem ser baixados nem visualizados** depois de salvos.
> - **Nunca** faça commit do arquivo `.jks` nem de arquivos `.b64` no repositório.
> - Se você perder essa chave, o Android **não deixará instalar novas atualizações** por cima do app já instalado — será obrigatório desinstalar o app (perdendo os dados locais) para instalar uma versão assinada com outra chave.

## 2. Converter a chave para Base64

Para armazenar `release.jks` como secret no GitHub Actions, converta o arquivo para Base64 em uma única linha.

### PowerShell (Windows)

Copiar direto para a área de transferência:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard
```

Ou salvar em um arquivo temporário (apague-o logo após colar no GitHub):

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Content -NoNewline release.jks.b64
```

### Bash (Linux / Git Bash / macOS)

Linux ou Git Bash:

```bash
base64 -w 0 release.jks
```

macOS:

```bash
base64 -i release.jks | tr -d '\n'
```

## 3. Cadastrar os Secrets no GitHub

No repositório do GitHub, acesse **Settings → Secrets and variables → Actions → New repository secret** e crie os 4 secrets abaixo:

| Secret | Valor |
|---|---|
| `KEYSTORE_BASE64` | Conteúdo Base64 do arquivo `release.jks` gerado no passo 2 |
| `KEYSTORE_PASSWORD` | Senha da keystore definida no `keytool` |
| `KEY_ALIAS` | Alias da chave (`organizer`) |
| `KEY_PASSWORD` | Senha da chave (se usou a mesma da keystore, repita o valor) |

## 4. Configurar o repositório no app

No arquivo `gradle.properties`, preencha a propriedade `updateRepo` com o dono e o nome do repositório (não é segredo):

```properties
updateRepo=seu-usuario/personal-organizer
```

Esse valor é embutido em `BuildConfig.UPDATE_REPO` para que o atualizador interno saiba onde buscar os Releases.

## 5. Publicar uma nova versão

A publicação acontece automaticamente quando uma **tag anotada** no formato `vX.Y.Z` (ex.: `v1.0.0`, `v1.2.0`) é enviada ao GitHub. Tags com outro formato (como `v1.2`, `1.2.3` ou `v1.0.0-beta`) fazem o workflow falhar de propósito para evitar APKs com versão inválida.

1. Garanta que o branch principal está limpo, testado e atualizado.
2. Crie uma tag anotada com as novidades da versão na mensagem:

```bash
git tag -a v1.0.0 -m "Novidades:
- Primeira versão do Personal Organizer
- Check-in diário, Segundo cérebro, Progresso e widgets"
```

   (Para uma nota curta de uma linha: `git tag -a v1.0.0 -m "Novidades: primeira versão estável"`.)

3. Envie a tag para o GitHub:

```bash
git push origin v1.0.0
```

### O que o workflow faz automaticamente

Ao receber a tag `vX.Y.Z`, o workflow `.github/workflows/release.yml`:
1. Valida o formato `vX.Y.Z` e extrai `X.Y.Z` como `versionName` e `major*10000 + minor*100 + patch` como `versionCode`.
2. Roda os testes unitários (`./gradlew testDebugUnitTest`).
3. Compila e assina o APK com a chave dos secrets (`assembleRelease`).
4. Renomeia o APK para `personal-organizer-X.Y.Z.apk`.
5. Cria o GitHub Release com o APK anexado, usando o texto da tag anotada como notas da versão (ou gerando notas automaticamente se a mensagem estiver vazia).
