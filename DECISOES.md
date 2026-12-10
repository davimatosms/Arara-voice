# Decisões do Projeto

App de ditado por voz, local e open source, focado em português brasileiro.
## Identidade: projeto brasileiro

- **O projeto é brasileiro**, sempre. Feito por brasileiros, para brasileiros.
- **Público:** pessoas que sofrem com ferramentas de ditado que não entendem bem o português brasileiro.
- **Propósito:** ser o app de ditado que entende o PT-BR de verdade, com sotaques, gírias e pontuação certos.
- **O mascote é uma arara brasileira** (espécie a escolher; ver Conceito visual).
- Essa identidade guia nome, visual, textos do app e prioridades técnicas: o PT-BR vem sempre em primeiro lugar.

## Nome

**Arara** (definido por enquanto). É curto, simples, todo brasileiro conhece e funciona bem numa futura landing page. O mascote passa a ser uma **arara brasileira**.

Conflito de marca não é problema: o projeto é open source e não será vendido.

Descartados: Parrot, Currupaco, Louro, Tagarela, Ajuru, Maracanã.

Candidatos atuais:

- **Papo**: conversa ("bater papo") e também a parte do pescoço das aves.
- **Pena**: a pena do papagaio e a pena de escrever.
- **Dito**: "o que foi dito"; lembra "dito e feito".
- **Bico**: o bico do papagaio; "abrir o bico" é falar.
- **Pio**: o som da ave; "não deu um pio".
- **Arara**: ave brasileira, curta e sonora.
- **Falaê**: "fala aí", bem informal e brasileiro.

## Motivação

O FluidVoice erra muito no reconhecimento de PT-BR. A ideia é criar uma alternativa leve, que rode na máquina do usuário e sirva também como projeto de portfólio.

## Plataforma

- **Windows** desde a v0.1.0. **macOS** (Apple Silicon e Intel) a partir da v0.2.0: `.dmg` pelo GitHub Actions, sem Developer ID (assinatura ad-hoc). Detalhes em `docs/macos.md`.
- No macOS: dados em `~/Library/Application Support/Arara`, colar com Cmd+V, "Abrir ao iniciar sessão" por LaunchAgent, barra de menus no lugar da bandeja. O atalho e o colar precisam da permissão de Acessibilidade; sem ela o app abre mesmo assim e orienta o usuário.
- **Linux (beta)** em AppImage. Dados em `$XDG_DATA_HOME/Arara` (ou `~/.local/share/Arara`). Colar automático também no Wayland.

## Linguagem e stack

| Área | Escolha | Observação |
|---|---|---|
| Linguagem | Java 21+ | |
| Reconhecimento de voz | whisper.cpp via JNI (`whisper-jni`) e Parakeet (sherpa-onnx) | Parakeet é o modelo "Rápido" (ver Modelo e qualidade) |
| Captura do microfone | `javax.sound.sampled` | 16 kHz, mono, PCM (formato do Whisper) |
| Atalho global (teclado e mouse) | JNativeHook | Java puro não captura teclas fora da janela |
| Colar o texto | Clipboard + `java.awt.Robot` (Ctrl+V) | Mais compatível entre apps |
| UI | `SystemTray` + Swing com FlatLaf | JavaFX é pesado demais para isso |
| Instalador | Windows: Inno Setup (`instalador/arara.iss`), com JRE embutido por `jpackage`; macOS: `.dmg`; Linux: AppImage | |
| Modelo | Baixado na primeira execução | Opções: leve / equilibrado / preciso / rápido |

## Aceleração (GPU)

- **Windows e Linux: só CPU.** O whisper empacotado só roda em CPU fora do Mac, então a opção Aceleração (CPU/Vulkan) não fazia nada e foi escondida (#145). Início e barra do modelo mostram "CPU". Um `accel=VULKAN` antigo salvo é ignorado.
- **Mac: GPU (Metal) com proteção.** O backend pode dar `abort()` nativo, que Java não captura. Por isso `Gpu.java` grava o marcador `gpu-em-teste` antes de usar a GPU e apaga quando passa; se sobrar na partida seguinte, volta para o processador e avisa o usuário. No M1 (família Apple7, onde o Metal do whisper.cpp 1.7.1 aborta) o padrão é CPU.
- **CPU sem AVX2 (Windows x64):** o `whisper-jni.dll` oficial usa AVX2 e morre com instrução ilegal em CPUs antigas (#146). Mesmo padrão do marcador: `CpuFallback` grava `whisper-nativo-em-teste` antes de carregar e, se sobrar, passa a usar uma DLL genérica (`whisper-generico`, compilada sem AVX/AVX2/FMA pelo workflow `whisper-generico.yml`). A detecção prévia usa `IsProcessorFeaturePresent`. Sem a DLL genérica no build, o app mostra uma mensagem em pt-BR em vez de travar.
- **CUDA: melhoria futura.** Só funciona em NVIDIA e deixa o instalador centenas de MB maior.

## Modelo e qualidade em PT-BR

- Modelo principal ("Preciso"): Whisper `large-v3-turbo` quantizado (q8_0, ~874 MB). Até a v0.4.5 era o q5_0: quem já o tem segue nele enquanto o q8_0 baixa em segundo plano; só depois de baixado e conferido o q5_0 é apagado (libera ~550 MB). Falhou ou cancelou, o q5_0 segue valendo. Para máquinas fracas: `small` ou `base`.
- **Modelo "Rápido"** (#130): NVIDIA Parakeet TDT 0.6B v3 (int8, ONNX) via sherpa-onnx, só CPU, ~670 MB. No benchmark com voz real teve 27% de WER contra 34% do Preciso, 2-3x mais rápido. Como usa ~2-3 GB de memória, **só um motor fica carregado por vez** (`ModelRouter`: Parakeet para o Rápido, Whisper para os outros).
- **Download robusto** (#147): o `.part` é mantido e retomado por `Range`; sem bytes por 30 s aborta; 3 tentativas automáticas em erro transitório (não em TLS, HTTP 4xx, disco ou checksum); usa o proxy do sistema; os erros são classificados em pt-BR (sem conexão, DNS, certificado, HTTP, disco) e a tela de erro tem "Copiar diagnóstico". Antes, qualquer falha virava "Sem internet".
- Forçar `language="pt"`, porque a detecção automática erra em áudio curto.
- Usar um *initial prompt* em PT-BR com pontuação para orientar o estilo da saída.
- Dicionário de termos do usuário (nomes, jargões) aplicado no pós-processamento.

## Interação (fluxo de uso)

1. O usuário aciona o atalho, e o sistema **começa a escutar**.
2. Enquanto escuta, aparece um **pop-up com uma barrinha de áudio** se mexendo conforme a voz, para mostrar que o microfone está funcionando.
3. O usuário aciona **o mesmo atalho de novo**. O sistema para, transcreve, **salva no histórico** e depois **cola o texto** onde estiver o cursor.
4. **Esc** cancela sem colar.
5. **Aviso "Não colou"** (#129): se nenhum campo de texto estava em foco, aparece um pop-up com o ditado e o botão Copiar (some em 5 s). O texto continua no histórico e o colar é tentado como sempre. Só avisa quando há certeza (`FocusProbe` = NO); na dúvida (UNKNOWN) cola sem avisar, para não gerar alarme falso. No Windows só detecta a área de trabalho em foco; no Linux ainda não avisa. Dá para desligar em Configurações › Geral.

### Pop-up de gravação

O print do FluidVoice serviu só para mostrar a **função**. O design do nosso app será **totalmente próprio**, com identidade visual diferente. O visual ainda vai ser definido.

Requisitos funcionais (valem para qualquer design):

- Mostra que o microfone está captando, com um indicador animado que reage ao volume da voz.
- Mostra o estado atual: ouvindo / transcrevendo.
- Fica sempre por cima das outras janelas e **não rouba o foco**, para o colar ir para a janela certa.
- É pequeno e não atrapalha o que o usuário está fazendo.

#### Conceito visual: arara 8-bit

O mascote do app é uma **arara em pixel art (8-bit)** sentada num galho, que reage ao que escuta.

- **Galho:** a arara fica empoleirada, com as patinhas no galho. As **ondinhas de som** aparecem ao longo do galho e se mexem conforme o volume da voz.
- **Escutando (há fala):** a arara reage ao volume, não às palavras. Bate as asas, mexe a cabeça, abre o bico e faz pequenas animações variadas para não ficar repetitivo.
- **Silêncio:** inclina a cabeça e aparece um **"?"** acima dele, como se não estivesse entendendo. Dispara após alguns segundos sem fala (valor a definir, ex.: 2–3 s).
- **Transcrevendo:** animação própria, ainda a definir (ex.: arara "pensando").
- Referência de estilo: o polvo 8-bit do projeto Octo, de um colega (octo.marujo.dev). Serve só como referência de estilo; a arara não deve copiar os elementos dele (círculo de fundo, chapéu de marinheiro, ícones de terminal).
  - O que aproveitar: pixel art com contorno escuro, paleta pequena e viva, olhos grandes com brilho (personagem fofo e expressivo), poucas partículas animadas em volta (no Octo são bolhas; no nosso podem ser notas musicais ou ondinhas de som) e um fundo escuro que faz o personagem se destacar.
  - Espécie (a escolher): **arara-canindé** (azul e amarela, cores do Brasil), **arara-vermelha** ou **arara-azul** (do Pantanal). Evitar a ararinha-azul por causa da associação com o filme "Rio".

Ferramentas para criar o personagem:

- **Rascunho inicial:** o Claude gera os sprites por código (uma matriz de pixels transformada em PNG por um script) e mostra uma prévia para aprovar. Não precisa instalar nada para isso.
- **Refinamento manual:** **LibreSprite** (gratuito), **Piskel** (gratuito, roda no navegador) ou **Aseprite** (pago, cerca de US$ 20, padrão do mercado para pixel art e animação).
- Formato final: spritesheet PNG com fundo transparente, em grade pequena (ex.: 32×32 ou 48×48 pixels), ampliada em escala inteira para não borrar.

Implementação:

- Sprites em PNG (spritesheet), um conjunto de quadros por estado: ocioso, escutando, silêncio, transcrevendo.
- Animação desenhada em Swing (janela sem borda e com fundo transparente), trocando de quadro com um timer.
- O estado vem do VAD (fala ou silêncio) e o nível do áudio (RMS) controla as ondinhas e a intensidade das reações.
- A arte precisa ser própria ou ter licença livre, porque o projeto é open source. Ferramenta sugerida para desenhar: Aseprite ou LibreSprite (gratuito).

### Histórico

- **Toda** transcrição é salva no histórico, com data e hora, **antes** de tentar colar.
- Se o colar falhar (ou se a gravação for encerrada pelo limite de silêncio), o texto continua no histórico e não se perde.
- Tela "Histórico" no app: lista as transcrições, com um botão de copiar em cada uma.
- **Sem limite de itens**: tudo o que o usuário falar fica salvo.
- **Formato: JSON simples**, sem SQLite. Mais especificamente JSON Lines (`historico.jsonl`), com um objeto JSON por linha. Cada transcrição nova é só acrescentada no fim do arquivo, sem reescrever tudo. Isso continua rápido com histórico grande, e um travamento no meio do salvamento não corrompe as entradas antigas.
- Exemplo de linha: `{"data":"2026-11-13T14:32:05","texto":"..."}`
- **Local e por usuário**: salvo na pasta de dados do usuário (`%APPDATA%\Arara` no Windows, `~/Library/Application Support/Arara` no macOS, `~/.local/share/Arara` no Linux). Cada pessoa na mesma máquina tem o seu histórico, e nada sai do computador.
- O texto fica em disco sem criptografia, então é preciso ter um botão para apagar o histórico.

### Atalho

- Modo **toggle**: aperta uma vez para começar e de novo para terminar. Não é preciso segurar.
- **Padrão: Ctrl+Shift+Space** (decidido em 2026-11-13). O JNativeHook não engole teclas, então o atalho também chega ao app em foco, e alguns apps digitam um espaço com ele (o Bloco de Notas do Windows 11 digita U+00A0). Medidos e descartados: Ctrl+Shift+F12 (difícil de lembrar e de apertar), Ctrl+Alt+Space e Ctrl+Alt+Shift+Space (chegam ao terminal como Esc), Ctrl+Alt+D (manda Ctrl+D ao terminal), Ctrl+Shift+D (duplica a aba do Windows Terminal). Shift+Space digita espaço em todo lugar.
- **macOS: o mesmo Ctrl+Shift+Space** (decidido em 2026-11-14). Lá ele não é atalho do sistema e Ctrl não digita caractere. Descartados: Cmd+Space (Spotlight), Ctrl+Space e Ctrl+Option+Space (fonte de entrada), Cmd+Option+Space (busca do Finder), Ctrl+Cmd+Space (emojis), Option+Space (digita espaço não separável) e Cmd+Shift+Space (Inteligência Visual no macOS 27 e Acesso Rápido do 1Password). No Mac, Option sem Cmd ou Ctrl digita símbolos, como o AltGr.
- A tela Início mostra um aviso quando o atalho usa Espaço, orientando a trocar se aparecer espaço extra.
- **O usuário pode trocar** por qualquer combinação de teclas ou por um **botão do mouse** nas configurações.
- Atenção: no Windows, Ctrl+Alt sozinho equivale ao **AltGr**, que no ABNT2 digita `/ ? ° ª º`. O padrão final não pode ser só Ctrl+Alt.
- **Segurar uma tecla** (decidido em 2026-11-28, por enquanto só no Windows): alternativa ao atalho, ligada nas Configurações e desligada por padrão. Com ela ligada, o atalho normal e o botão do mouse não valem (é um ou outro). Segurar a tecla escolhida (padrão **CapsLock**) pelo tempo escolhido (padrão **1,5 s**, de 0,5 a 3 s) começa a ouvir; soltar cola. Outra tecla antes do tempo desiste (é a pessoa digitando); depois do tempo, cancela o ditado. Toque rápido mantém a função normal da tecla.
  - O JNativeHook não engole o CapsLock, então segurá-lo liga as maiúsculas. Quando o ditado foi ativado, o Arara aperta o CapsLock de novo ao soltar (Robot) e o estado volta ao de antes; esses eventos do próprio Arara são ignorados. Vale também para NumLock e ScrollLock.
  - Fora do Windows fica de fora: no macOS o CapsLock não manda soltar confiável, e no Wayland precisaria do evdev e de tirar o atalho do GNOME.

### Limite de segurança

- Se ficar **5 minutos sem detectar fala**, a gravação é desligada sozinha.
- Enquanto houver fala, a gravação **não** é interrompida, seja qual for a duração.
- Quando o limite dispara, o que já foi dito é transcrito, salvo no histórico e colado.
- Precisa de VAD (detecção de voz) para separar silêncio de fala. Candidato: Silero VAD, ou o VAD que já vem no whisper.cpp.

## Design do app (janela principal)

Ferramenta de design: **FigCraft** (app local). O design começa nele depois que as decisões abaixo forem fechadas.

### Referência: FluidVoice (estrutura, não visual)

Prints do FluidVoice recebidos em 2026-11-13. Servem como base de **estrutura e funções**. O visual (cores, botões, tipografia) será próprio e ainda vai ser definido com as referências de design que o usuário vai mandar.

O que o FluidVoice tem:

- **Layout:** barra lateral fixa à esquerda (logo, menu, cartão de perfil embaixo) e conteúdo à direita. Tema escuro, com destaque azul no item ativo e verde para estados "ok".
- **Selo de status** no canto superior direito (ex.: "Pasted") mostrando o resultado da última ação.
- **Home:** checklist de configuração (modelo de voz, microfone, motor de voz, inserção de texto, histórico), cada item com selo "Done"/"On". Embaixo, cartão "Pronto para ditar" com botão grande de microfone, o atalho atual e uma barra de nível de áudio.
- **Histórico:** busca, botões de atualizar e apagar, contador de ditados. Lista à esquerda (app de origem, tempo relativo, prévia do texto, aviso quando não detectou fala) e detalhes à direita (data, botões de copiar, texto final e transcrição original).
- **Configurações:** tela separada com "Voltar ao app", busca, e seções com título e subtítulo: Perfil, Geral, Atalhos, Voz e captura, Texto, Histórico, Privacidade.
- Outras seções do menu: Voice Engine, AI Enhancements, Insights, Custom Dictionary.

O que aproveitar no Arara (proposta, a confirmar):

- Barra lateral + conteúdo, tema escuro.
- Home com status do que está pronto e o cartão de ditar (com a arara no lugar do botão de microfone).
- Histórico em duas colunas: lista + detalhes, com busca e botão de copiar.
- Configurações com seções de título + subtítulo.
- Menu enxuto na v1: Início, Histórico, Dicionário, Configurações. Sem "AI Enhancements" e "Insights" por enquanto.
- Todos os textos em PT-BR.
- Ainda sem dono: origem do ditado (nome do app) no histórico, e guardar "texto final" separado do "original" (só faz sentido se houver pós-processamento, como o dicionário).

### Identidade visual (a definir)

- **Botões bem arredondados** (formato pílula). Cartões com cantos grandes.
- **Cores que lembram o Brasil**, próximas das cores da arara: verde (tom de maçã verde) como cor principal, azul como contraste, amarelo como apoio. As mesmas cores valem para a futura landing page.
- Texto escuro sobre os botões verdes, texto branco sobre os azuis. Todo par texto/fundo precisa de contraste de pelo menos 4.5:1.
- **Paleta escolhida: A · Canindé** (2026-11-13). Prévia em `arte/paletas/paleta-a-caninde.png`, gerada por `arte/gerar_paletas.py`. B e C descartadas.

| Token | Hex | Uso |
|---|---|---|
| Verde | `#6CC93A` | Cor principal: botão principal, estado "Pronto", barra de áudio |
| Verde claro | `#9BE36A` | Hover e destaques do verde |
| Azul | `#1C72CF` | Contraste: botões secundários, estado "Ouvindo" |
| Amarelo | `#FFC93C` | Apoio: estado "Transcrevendo", avisos |
| Fundo | `#0F1712` | Fundo da janela |
| Superfície | `#18221B` | Cartões e barra lateral |
| Borda | `#2A3A2E` | Bordas e divisórias |
| Texto | `#EEF5EC` | Texto principal |
| Texto suave | `#9AAE9E` | Subtítulos e textos secundários |
| Texto escuro | `#0B140D` | Texto sobre verde e amarelo |

Contraste: texto escuro sobre verde 9.0:1, branco sobre azul 4.8:1, texto sobre fundo 16.4:1.
- **Tipografia: Nunito Sans** (licença OFL). Arredondada, combina com os botões em pílula.
- **Ícones: Lucide** (licença ISC), traço fino.

## Melhorias futuras

- Aceleração via CUDA.
- Aviso "Não colou" via UI Automation no Windows (hoje só detecta a área de trabalho).

## Pendências

- [x] Nome: Arara.
- [x] Receber a referência do polvo 8-bit.
- [x] Espécie: arara-canindé. Rascunho v1 em `arte/` (gerado por `arte/gerar_arara.py`).
- [x] Visual escolhido: v3, mais cartunizada (cabeça grande, olhos grandes, asas abertas), baseada numa imagem gerada no Gemini. Grade 31×42 em `arte/arara-v3.png`, gerada por `arte/gerar_arara.py`. v1 e v2 descartadas.
- [ ] Criar os sprites da arara (ocioso, escutando, silêncio, transcrevendo).
- [x] `whisper-jni` mantido (1.7.1); Vulkan não é usado fora do Mac.
- [x] Parakeet v3 testado e incluído como modelo Rápido (#130).
- [x] Paleta de cores: A · Canindé. Botões em pílula.
- [x] Tipografia: Nunito Sans. Ícones: Lucide.
- [ ] Desenhar as telas no FigCraft: Início, Histórico, Configurações e o pop-up de gravação. Rascunho V1 (2026-11-13) em `design/arara-v1.figcraft`: Estilo, Início, Histórico, Dicionário, Configurações e Pop-up. Falta revisar e aprovar.
- [x] Definir o atalho padrão: Ctrl+Shift+Space, com aviso na tela Início.
- [x] Limite de 5 min de silêncio: transcreve, salva no histórico e cola.
- [x] Histórico: JSON Lines, sem limite de itens, local e por usuário.
- [ ] Medir a latência real em CPU (há log `fim→colado N ms (modelo X)` para comparar modelos).
