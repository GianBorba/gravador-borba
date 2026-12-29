# Gravador Borba - Android

App pessoal para gravar automaticamente:

- ligação normal do telefone
- ligação de voz do WhatsApp e WhatsApp Business

Ele salva em `.m4a`, mostra a lista no app, toca, compartilha e apaga.

## A verdade sobre o Android atual

Desde o Android 9/10, app comum não tem acesso ao áudio interno da ligação
(`VOICE_CALL` é só para app do sistema). Por isso esta v1 usa o mesmo caminho
dos gravadores conhecidos:

1. Serviço de Acessibilidade detecta a ligação.
2. Grava pelo microfone com a fonte `VOICE_RECOGNITION`.
3. Liga o viva-voz automaticamente para o microfone captar o outro lado.

Resultado depende do aparelho. Em alguns modelos sai os dois lados bem,
em outros o outro lado sai baixo, e com fone Bluetooth normalmente só sai
a sua voz.

Este app não vai para a Google Play usando Acessibilidade para gravar
ligação. É para instalar direto (APK) no seu aparelho.

## Como compilar

1. Abra a pasta no Android Studio.
2. Espere o Gradle sincronizar e baixar as dependências.
3. Conecte o celular com depuração USB ou use Build > Build APK(s).
4. Instale e abra o Gravador Borba.

Se o Android Studio pedir para criar/atualizar o Gradle Wrapper, aceite.

## Configuração no celular, nesta ordem

1. Botão 1: permitir microfone, telefone e notificações.
2. Botão 2: Acessibilidade > Apps instalados > Gravador Borba (ligações) > Ligar.
   No Android 13+, se aparecer "configuração restrita", vá em
   Configurações > Apps > Gravador Borba > menu de três pontos >
   Permitir configurações restritas, depois volte na Acessibilidade.
3. Botão 3: permitir aparecer sobre outros apps.
4. Botão 4: ignorar otimização de bateria.
5. Deixe ligados: gravar normal, gravar WhatsApp e viva-voz automático.
6. Fonte de áudio: comece em `VOICE_RECOGNITION`.

## Teste certo

Faça nesta ordem, 20 segundos cada, falando os dois lados:

1. Ligação normal.
2. Ligação do WhatsApp.
3. Abra o app e ouça os arquivos `Ligacao_...m4a` e `WhatsApp_...m4a`.

Se só sair a sua voz ou o outro lado sair muito baixo:

1. Troque a fonte para `MIC`, teste os dois de novo.
2. Troque para `VOICE_COMMUNICATION`, teste os dois de novo.
3. Anote qual fonte funcionou em cada tipo de ligação.

Não teste com fone Bluetooth na primeira vez.

## Onde ficam os arquivos

`Android/data/com.borba.gravador/files/Music/Gravacoes/`

Também dá para compartilhar direto pela lista do app.

## Limites conhecidos da v1

- Não grava com o celular desligado, sem bateria ou com o app forçado a parar.
- Alguns fabricantes matam o serviço se a bateria estiver otimizada.
- Ligação do WhatsApp pode começar a gravar já no toque/chamada.
- Se você desligar o viva-voz no meio, o outro lado pode sumir.
- Não tem transcrição, nuvem nem backup automático.

## Uso

Grave só ligação da qual você participa. Não instale escondido no celular
de outra pessoa e não divulgue gravação de conversa privada sem necessidade.
