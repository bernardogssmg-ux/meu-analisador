# MeuAnalisador (`v0.2.0`)

Aplicativo Android pessoal, **100% local e offline**, desenvolvido em **Kotlin + Jetpack Compose** (Material 3, `minSdk 26` / `targetSdk 35`) para análise de conversas exportadas do WhatsApp (`.txt` ou `.zip`).

Sem login, sem servidor, sem anúncios e sem rastreadores — todo o processamento acontece diretamente no celular.

## Estrutura do projeto

Módulos principais em `app/src/main/java/br/bernardo/meuanalisador/`:

- `parser/` — leitura e interpretação de conversas exportadas do WhatsApp (`.txt` e `.zip`).
- `analytics/` — cálculo de estatísticas 1:1 e em grupo, tempo de resposta, séries temporais e frequência de palavras.
- `verdict/` — análise e leitura geral baseada em regras locais.
- `storage/` — armazenamento local do histórico de relatórios.
- `ui/` — telas e gráficos em Jetpack Compose + Material 3.
- `model/` — modelos de dados da conversa, métricas e relatórios.

## Download do APK

Baixe o APK pronto para instalar na aba **[Releases](https://github.com/bernardogssmg-ux/meu-analisador/releases)**.

## Como compilar e testar

```powershell
# Gerar APK de debug
.\gradlew.bat assembleDebug

# Rodar testes unitários
.\gradlew.bat testDebugUnitTest
```
