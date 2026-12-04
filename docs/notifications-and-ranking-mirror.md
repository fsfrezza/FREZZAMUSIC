# Notificações do FREZZAMUSIC

Cadastre o pacote `com.frezzamusic.app` no Firebase. Configure as variáveis de repositório `FREZZAMUSIC_FIREBASE_APP_ID`, `FREZZAMUSIC_FIREBASE_API_KEY`, `FREZZAMUSIC_FIREBASE_PROJECT_ID` e `FREZZAMUSIC_FIREBASE_SENDER_ID` usando respectivamente `mobilesdk_app_id`, `current_key`, `project_id` e `project_number` do google-services.json. Use somente a configuração do cliente Android. Os workflows Android repassam essas variáveis ao Gradle.

No console Firebase, use **Mensagens → Nova campanha → Notificações**. Escreva título e mensagem, teste no seu aparelho e selecione o tópico `frezzamusic`. Para abrir um álbum ou faixa, inclua o dado personalizado `content_url` com o link gerado pelo compartilhamento do aplicativo. A primeira execução do APK configurado inscreve a instalação no tópico, e o Android controla a permissão de exibir alertas.

# Espelho do ranking no Drive

A API continua recebendo as reproduções e calculando o total global. Para manter uma cópia pública de contingência, configure a variável de repositório `FREZZAMUSIC_RANKINGS_DRIVE_ID` com o ID de um JSON do Drive e compartilhe o arquivo para edição com a conta de serviço. Configure a credencial JSON da conta de serviço no segredo `FREZZAMUSIC_RANKINGS_DRIVE_CREDENTIALS`. Ative a API do Drive no projeto da conta.

O workflow **Mirror global rankings to Drive** atualiza os bytes do JSON existente. O agendamento exige que o workflow esteja na branch padrão. O APK precisa ser compilado com o ID da cópia, e consulta o Drive quando a API está indisponível e a cópia tem até 20 minutos.
