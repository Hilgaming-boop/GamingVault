# Publicação Automática do GamingVault (GitHub Releases + Firebase Hosting)

O workflow **Build & Release APK** (`.github/workflows/release-apk.yml`) automatiza todo o lançamento:
1. Compila o APK assinado (`GamingVault-<tag>.apk`)
2. Calcula o hash SHA-256
3. Publica o APK no **GitHub Releases**
4. Gera e publica `hosting/public/version.json` no **Firebase Hosting** (`live`)
5. Salva o `version.json` atualizado de volta no branch principal (`[skip ci]`)

## 1. Gerar a chave de assinatura (apenas uma vez)

Se ainda não tiver uma keystore de release (`my-upload-key.jks`), gere localmente com o alias `upload`:

```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias upload
```

> Guarde a `my-upload-key.jks` e as senhas em segurança. Perder essa chave impede atualizar o app por cima das instalações existentes. **Nunca envie o `.jks` para o Git.**

Converter para Base64:
- **Linux:** `base64 -w 0 my-upload-key.jks`
- **macOS:** `base64 -i my-upload-key.jks | tr -d '\n'`
- **Windows (PowerShell):** `[Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks"))`

## 2. Criar o `FIREBASE_SERVICE_ACCOUNT` (apenas uma vez)

1. Abra o **Google Cloud Console** do projeto `gen-lang-client-0543998933` → **IAM e administrador → Contas de serviço**.
2. Clique em **Criar conta de serviço** (ex.: `github-hosting-deploy`).
3. Conceda o papel **Administrador do Firebase Hosting** (`Firebase Hosting Admin`).
4. Abra a conta criada → aba **Chaves → Adicionar chave → Criar nova chave → JSON**.
5. Copie o conteúdo inteiro do arquivo `.json` baixado para usar no Secret abaixo (e apague o arquivo local depois se quiser).

## 3. Cadastrar os Secrets no GitHub

No repositório, vá em **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Obrigatório | Valor |
| :--- | :---: | :--- |
| `KEYSTORE_BASE64` | Sim | Conteúdo Base64 da `my-upload-key.jks` |
| `STORE_PASSWORD` | Sim | Senha da keystore |
| `KEY_PASSWORD` | Sim | Senha da chave (`upload`) |
| `FIREBASE_SERVICE_ACCOUNT` | Sim | JSON da conta de serviço com Firebase Hosting Admin |
| `UNITY_GAME_ID` | Opcional | Game ID da Unity Ads |
| `UNITY_REWARDED_PLACEMENT_ID` | Opcional | Ex.: `Rewarded_Android` |
| `UNITY_INTERSTITIAL_PLACEMENT_ID` | Opcional | Ex.: `Interstitial_Android` |
| `UNITY_BANNER_PLACEMENT_ID` | Opcional | Placement direto de Banner |
| `UNITY_ADS_TEST_MODE` | Opcional | `false` em produção (`true` para testes) |

Confirme também em **Settings → Actions → General → Workflow permissions** que **Read and write permissions** está ativado.

## 4. Lançar uma nova versão (1 passo)

1. Aumente `versionCode` (ex.: `1 → 2`) e `versionName` (ex.: `"1.0" → "1.1"`) em `app/build.gradle.kts` e envie para o GitHub.
2. Dispare o lançamento:
   - **Pela interface:** **Actions → Build & Release APK → Run workflow**, informe a tag (ex.: `v1.1`) e opcionalmente as novidades (uma por linha).
   - **Por tag Git:**
     ```bash
     git tag v1.1
     git push origin v1.1
     ```

Pronto! Em poucos minutos o novo APK estará no GitHub Releases e o `version.json` já estará no ar no Firebase Hosting — os usuários receberão o diálogo de atualização automaticamente com download interno e verificação SHA-256.
