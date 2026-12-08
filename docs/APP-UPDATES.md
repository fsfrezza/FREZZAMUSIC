# Atualizações do FREZZAMUSIC

A partir da build 10009, mantenha o pacote `com.frezzamusic.app` e assine com a mesma chave de produção. O SHA-256 do certificado é `3db855af041458ea47336ee0fe512a248de9455e45ef849def9c9378f7dd41df`. A migração de uma instalação com assinatura anterior exige uma reinstalação única.

## Gerar uma versão

1. Aumente o `versionCode` e ajuste o `versionName` em `app/build.gradle.kts`. A build 10009 mantém o nome de versão 1.0.0.
2. Gere somente `assembleFrezzamusicRelease`, com a chave de produção. O fluxo manual **Signed FREZZAMUSIC delivery** usa os segredos `FREZZAMUSIC_KEYSTORE_BASE64`, `FREZZAMUSIC_KEYSTORE_PASSWORD`, `FREZZAMUSIC_KEY_ALIAS` e `FREZZAMUSIC_KEY_PASSWORD` e verifica o certificado antes de disponibilizar o APK.
3. Na assinatura local, use o APK sem assinatura gerado pela compilação do GitHub, assine com `apksigner` e confira o certificado acima. O backup privado `FREZZAMUSIC-Chave-Assinatura-10009-PRIVADO.zip` contém o keystore e as credenciais. Confirme que o backup pode ser recuperado antes de publicar. Guarde-o em acesso privado, fora do Git.
4. Disponibilize o APK assinado no Drive e confirme o download público. Depois publique em `web/updates.json`, na entrada `com.frezzamusic.app`, o código, o nome da versão e o ID do arquivo corretos.

O app consulta `https://fsfrezza.github.io/FREZZAMUSIC/updates.json`. Ao escolher **Baixar e atualizar**, ele valida pacote, assinatura e código do APK e abre o instalador do Android. A atualização preserva os dados quando o APK tem a mesma assinatura. O Android pode exigir permissão para instalar desta fonte e confirmação da instalação.
