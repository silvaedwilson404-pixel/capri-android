 # Capri (app Android feito por fã)

 Assistente flutuante para Android: ela fica sobre os outros apps, conversa por voz e texto,
 toca músicas do celular, faz lembretes, alarmes, listas, olha fotos e aprende anotações.

 ## Aviso

 Este é um projeto de fã, sem fins lucrativos e sem ligação oficial com CD PROJEKT RED,
 Studio Trigger ou Netflix. A personagem Capri vem de Cyberpunk: Edgerunners.
 As imagens e animações pertencem aos seus donos e podem ser retiradas a pedido.

 ## Créditos

 - Inspirado no projeto de fã Capri (desktop), de mochiiwuff:
   github.com/mochiiwuff/capri-desktop (confira a licença deles).
 - IA de conversa e de imagens: Groq.
 - Reconhecimento de voz offline da palavra de ativação: Vosk (licença Apache 2.0),
   com o modelo pequeno de português.
 - Feito por uma pessoa que está aprendendo a programar, com ajuda do Claude (Anthropic).

 ## Privacidade

 - As chaves (como a do Groq) ficam só no celular. Nunca devem ser colocadas neste repositório.
 - Fotos enviadas para a Capri olhar são mandadas ao Groq para serem analisadas.

 ## Como montar

 O app é montado pelo GitHub Actions a cada mudança. O APK fica em Actions (artefato capri-apk)
 e as versões estáveis ficam em Releases.
