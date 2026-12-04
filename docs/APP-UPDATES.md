# Atualizações do FREZZAMUSIC

A partir da v1.0.0, mantenha o pacote `com.frezzamusic.app` e assine com a mesma chave de produção. O SHA-256 do certificado é `c12ce3529ee44e36a556726ea8370ff2e29566c8f8ffe96139de76d72a2db184`. A migração de uma instalação com assinatura anterior exige uma reinstalação única.

## Gerar uma versão

1. Aumente o `versionCode` e ajuste o `versionName` em `app/build.gradle.kts`. A v1.0.0 usa código 10000.
2. Gere somente `assembleFrezzamusicRelease`, com a chave de produção. O fluxo manual **Signed FREZZAMUSIC delivery** usa os segredos `FREZZAMUSIC_KEYSTORE_BASE64`, `FREZZAMUSIC_KEYSTORE_PASSWORD`, `FREZZAMUSIC_KEY_ALIAS` e `FREZZAMUSIC_KEY_PASSWORD` e verifica o certificado antes de disponibilizar o APK.
3. Na assinatura local, use o APK sem assinatura gerado pela compilação do GitHub, assine com `apksigner` e confira o certificado acima. Guarde a chave e as credenciais em acesso privado.
4. Disponibilize o APK assinado no Drive e confirme o download público. Depois publique em `web/updates.json`, na entrada `com.frezzamusic.app`, o código, o nome da versão e o ID do arquivo corretos.

O app consulta `https://fsfrezza.github.io/FREZZAMUSIC/updates.json`. Ao escolher **Baixar e atualizar**, ele valida pacote, assinatura e código do APK e abre o instalador do Android. A atualização preserva os dados. O Android pode exigir permissão para instalar desta fonte e confirmação da instalação.
