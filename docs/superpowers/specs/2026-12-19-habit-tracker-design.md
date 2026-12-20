# Personal Organizer — design

Data: 2026-12-19
Status: aprovado pelo usuário em 2026-12-19 para construção (incluindo a seção 5.8
expandida com todas as funcionalidades do Segundo cérebro).

App Android pessoal, 100% offline, que junta três coisas ligadas pelo dia:
um check-in diário de hábitos, um "segundo cérebro" pessoal (notas com foto, links,
lembretes recorrentes, datas importantes, listas, tarefas, quero ver/ler e acertos) e
uma visão simples de progresso (sequências). Distribuído só pelo GitHub do
autor, com atualização automática.

Mockups de referência (HTML, abrir no navegador):
- `mockups/telas-v1.html` — primeira versão do fluxo de check-in e do calendário
- `mockups/telas-v2.html` — versão atual: onboarding, lembrete, Hoje, nova categoria, página do dia, Cérebro, salvar link, Progresso
- `mockups/widgets-v1.html` — widgets da tela inicial

Quando v1 e v2 divergem, vale a v2.

---

## 1. Intenção e porquê

O usuário quer **melhorar alguns costumes e conseguir ver o próprio progresso**.
Para isso, todo dia ele faz um check-in curto, categoria por categoria (humor,
resumo do dia, água, exercício…). Junto com isso, quer um lugar para guardar
notas e links importantes, e tudo fica ligado ao dia em que foi feito, para
conseguir olhar um dia e ver o que aconteceu nele.

O app é para uso próprio, no celular Android do usuário. Não vai para a Play
Store.

## 2. Objetivos, não-objetivos, anti-objetivos

**Objetivos**
- Check-in diário rápido (cerca de 1 minuto), uma categoria por tela.
- Notificação diária no horário escolhido pelo usuário.
- Bom catálogo de categorias prontas, mais categorias criadas pelo usuário.
- Segundo cérebro ligado aos dias: notas (com foto), links com descrição, lembretes
  recorrentes, datas importantes, listas reaproveitáveis, tarefas soltas, lista de
  "quero ver ou ler" e controle de "quem deve a quem".
- Sequências (streaks) e um progresso simples de ler.
- Widgets na tela inicial para marcar coisas sem abrir o app (ex.: +250 ml de água).
- Funcionar 100% offline.
- Atualização automática a partir dos Releases do GitHub.

**Não-objetivos**
- iPhone, web ou desktop.
- Conta, login, servidor, sincronização em nuvem.
- Play Store.
- Analytics complexo (gráficos elaborados, correlações estatísticas na v1).
- Vários usuários num mesmo aparelho.
- Editor de texto rico nas notas.
- Armazenamento de senhas ou documentos sensíveis.

**Anti-objetivos** (se acontecer, falhou mesmo funcionando)
- Check-in que demora bem mais que um minuto ou parece burocrático.
- Qualquer função essencial que dependa de internet.
- Perder dados numa atualização do app.
- App insistente: mais de duas notificações de check-in por dia, ou notificações
  que o usuário não pediu.

## 3. Restrições

- Plataforma: Android, só o celular do usuário. UI apenas em português (pt-BR).
- Offline: todos os dados ficam no aparelho. A internet só é usada para
  (a) checar e baixar atualizações e (b) buscar o título de um link ao salvar.
  As duas coisas falham em silêncio sem conexão.
- Distribuição: APK instalado manualmente (sideload) a partir dos Releases do GitHub.
  O repositório pode ser público ou privado.
- O Android sempre pede um toque de confirmação para instalar uma atualização
  fora da Play Store. Isso não tem como contornar.
- O APK precisa ser assinado sempre com a mesma chave; se a chave se perder,
  atualizações deixam de instalar.

## 4. Abordagens consideradas

### Stack
| Opção | Prós | Contras |
|---|---|---|
| **Kotlin nativo** (Jetpack Compose + Room + Glance) — **escolhida** | Ferramenta oficial; widgets, notificações e "Compartilhar" na mesma linguagem e no mesmo processo; widget lê o mesmo banco do app | Sem iPhone no futuro sem reescrever |
| Flutter (Dart) | Abre porta para iPhone | Widgets exigem Kotlin mesmo assim → duas linguagens e uma ponte na parte mais importante |
| React Native / Expo | Aproveita JS/TS | Widgets e lembretes em segundo plano são o ponto mais frágil |

Escolhida por ser só Android, offline, e com widgets/notificações/compartilhar
como partes centrais. Decisão proposta por mim e aceita pelo usuário.

### Atualização
| Opção | Prós | Contras |
|---|---|---|
| **Atualizador dentro do app** — **escolhida** | Tudo integrado, mostra as novidades no próprio app | Uma tela e uma rotina a mais para construir |
| Obtainium (app de terceiros) | Zero código | Mais um app instalado; novidades aparecem fora |

Escolhida pelo usuário. Obtainium fica como plano B sem custo, se o atualizador
interno falhar algum dia.

## 5. O que foi decidido

Legenda: **(usuário)** = pedido ou decidido pelo usuário. **(proposta)** = sugerido
por mim e aprovado pelo usuário na conversa. **(minha decisão)** = decidido por
mim ao escrever este documento; o usuário pode revisar.

### 5.1 Navegação
Quatro abas: **Hoje**, **Dias**, **Cérebro**, **Progresso** (proposta).
Ajustes ficam num ícone de engrenagem na tela Hoje. Um botão flutuante "+"
em Hoje e no Cérebro abre um menu rápido de criação (Nota, Link, Lembrete,
Tarefa, etc.; dentro de um filtro específico do Cérebro, cria direto aquele tipo
ou oferece o menu) (minha decisão).

### 5.2 Primeira abertura (onboarding)
Três passos (proposta, ver `telas-v2.html`):
1. Boas-vindas curtas.
2. **Escolher categorias**: o catálogo agrupado (seção 5.4), com opção "Criar a minha".
3. **Lembrete**: horário (padrão 21:30) e dias da semana (padrão: todos).
   Aqui o app pede a permissão de notificação (Android 13+).

### 5.3 O "dia lógico"
- O dia vira às **4h da manhã** (proposta). Um check-in às 1h conta para o dia anterior.
  Esse horário é fixo na v1 (minha decisão).
- Tudo que é registrado ou concluído (valores do check-in, notas, links, conclusão de
  lembretes, tarefas, itens de "quero ver ou ler" e quitação de acertos) pertence a um
  dia lógico.
- Datas agendadas no calendário (vencimento de lembretes recorrentes e datas importantes)
  seguem a **data civil** do calendário (ex.: dia 15 é dia 15; aniversário é no dia exato),
  enquanto o registro de quando foi marcado como feito usa o dia lógico (minha decisão).

### 5.4 Categorias

**Tipos de resposta** (proposta) — seis tipos:

| Tipo | Exemplo | Campos de configuração |
|---|---|---|
| Sim ou não | Remédios | — |
| Número | Água (ml), Leitura (páginas) | unidade, meta opcional, sentido da meta (**pelo menos** / **no máximo**), passos rápidos para o widget (ex.: +250, +500) |
| Escala 1 a 5 | Humor, Energia | rótulos dos 5 níveis |
| Texto curto | Resumo do dia | limite de caracteres (padrão 140) |
| Lista de opções | — | as opções; escolha única |
| Sim + detalhe | Exercício | sub-perguntas mostradas só se "sim": uma lista de opções e/ou um número |

O "sentido da meta" é minha decisão: sem ele, "tempo de tela" não teria como
funcionar (a meta é ficar abaixo).

**Catálogo pronto** (19 categorias, usuário pediu "um número legal"; a lista
e os tipos são proposta):

| Grupo | Categoria | Tipo | Padrão |
|---|---|---|---|
| Corpo | 💧 Água | Número | ml, meta pelo menos 2000, passos +250/+500 |
| Corpo | 🏃 Exercício | Sim + detalhe | tipo: Caminhada, Corrida, Academia, Bike, Outro; duração: 15/30/45/60+ min |
| Corpo | 😴 Sono | Número | horas, meta pelo menos 7 |
| Corpo | 🥗 Alimentação | Sim ou não | "Comi bem hoje?" |
| Corpo | 👣 Passos | Número | passos, meta pelo menos 8000 (digitado à mão) |
| Corpo | 🚫 Sem álcool | Sim ou não | — |
| Corpo | 💊 Remédios | Sim ou não | — |
| Mente | 🙂 Humor | Escala 1–5 | Péssimo, Ruim, Normal, Bem, Ótimo |
| Mente | ⚡ Energia | Escala 1–5 | Muito baixa … Muito alta |
| Mente | 🧘 Meditação | Número | minutos, meta pelo menos 10 |
| Mente | 📖 Leitura | Número | páginas, meta pelo menos 10 |
| Mente | 🎓 Estudo | Número | minutos, meta pelo menos 30 |
| Mente | 🙏 Gratidão | Texto curto | "Pelo que você é grato hoje?" |
| Rotina | ✎ Resumo do dia | Texto curto | 140 caracteres |
| Rotina | ⏰ Acordar cedo | Sim ou não | — |
| Rotina | 📱 Tempo de tela | Número | horas, meta no máximo 3 |
| Rotina | 🌳 Ar livre | Sim ou não | — |
| Rotina | 👥 Social | Sim ou não | "Encontrou ou falou com alguém?" |
| Rotina | 💸 Gastos | Sim ou não | "Gastou só com o necessário?" |

Na primeira versão, as categorias prontas podem ter metas, unidades, passos
rápidos e frequência editados, mas não o tipo (minha decisão).

**Criar categoria** (usuário, tela em `telas-v2.html`): nome, ícone (emoji),
cor (paleta fixa), tipo, campos do tipo, frequência.

**Frequência** (proposta): todo dia · N vezes por semana · dias específicos da semana.
Uma categoria só aparece no check-in nos dias em que se aplica: "dias específicos"
só nesses dias; "N vezes por semana" aparece todo dia (minha decisão).

**Regras de edição** (proposta):
- O tipo não muda depois de criado.
- Apagar = **arquivar**: some do check-in e dos widgets, o histórico continua
  visível nas páginas dos dias. Dá para desarquivar.
- A ordem das categorias no check-in pode ser reordenada nos ajustes (minha decisão).

### 5.5 Check-in diário
- Uma tela por categoria ativa no dia, com barra de progresso "N de M" (usuário + proposta).
- Escala: tocar numa opção já avança. Os outros tipos têm "Próximo". Toda categoria
  tem "Pular" (minha decisão: pular é permitido e não conta como cumprido).
- Categorias de número que já receberam valor durante o dia (pelo widget)
  aparecem preenchidas com o total, editável.
- A última tela tem "Concluir o dia". **O check-in conta como feito quando o usuário
  chega ao fim**, mesmo tendo pulado itens (minha decisão).
- Dá para sair no meio; as respostas já dadas ficam salvas e o check-in continua
  de onde parou.
- **Dias anteriores** (proposta): dá para fazer o check-in de até 3 dias atrás
  (a partir da tela Dias ou de um aviso em Hoje), e editar qualquer dia passado
  pela página do dia.
- Limite do que mexe em sequência (minha decisão): **concluir um check-in que não foi
  feito e marcar pausa só valem até 3 dias atrás.** Para dias mais antigos, a página
  do dia permite editar as respostas de um check-in que já tinha sido concluído (o que
  pode mudar sequências de hábitos, já que elas são recalculadas) e adicionar notas e
  links, mas não permite criar um check-in novo nem marcar pausa.

### 5.6 Sequências (streaks)
- **Sequência de check-in**: dias lógicos seguidos com check-in concluído.
- **Sequência por hábito**, só para tipos que têm noção de "cumprido"
  (minha decisão):
  - Sim ou não / Sim + detalhe: cumprido = "sim".
  - Número com meta: cumprido = meta atingida no sentido configurado.
  - Número sem meta: cumprido = qualquer valor registrado.
  - Escala, texto e lista: sem sequência (são registros, não hábitos).
- **Todo dia**: conta em dias. **Dias específicos**: conta só nos dias programados.
  **N vezes por semana**: conta em **semanas** seguidas com a meta batida; a semana
  atual não quebra a sequência enquanto ainda dá para bater a meta. A semana começa
  no domingo (minha decisão; segue o calendário dos mockups).
- **Pausa** (proposta): um dia marcado como pausa (viagem, doença) não quebra nem
  soma em nenhuma sequência. Marca-se na página do dia ou na tela Hoje.
- O dia de hoje nunca quebra uma sequência antes de terminar.
- Guarda-se a **maior sequência** de cada coisa (recorde). O recorde nunca diminui
  (minha decisão).
- **Sequências são sempre calculadas a partir dos registros dos dias**, não somadas
  passo a passo (minha decisão). Consequência: preencher um dia esquecido dentro da
  janela de 3 dias recupera a sequência que a tela Hoje já mostrava como quebrada.
  Isso é intencional: é para isso que a janela existe.
- **Mudar as configurações de um hábito não reescreve o passado** (minha decisão).
  Cada valor registrado guarda a meta, o sentido da meta e a frequência vigentes
  naquele dia, e os dias passados são julgados por elas. Mudar a meta da água de
  2000 para 2500 ml não transforma dias antigos em "não cumpridos". Desarquivar uma
  categoria retoma a contagem do ponto em que estava; os dias em que ela ficou
  arquivada contam como "não aplicável", sem quebrar a sequência.

### 5.7 Lembretes do check-in e notificações
- **Lembrete diário** (usuário): no horário e nos dias escolhidos. Tocar abre
  direto o check-in. **Não toca se o check-in do dia já foi concluído** (proposta).
  O texto menciona a sequência atual quando for maior que zero.
- **Lembrete de resgate** (proposta): se às **22:30** o dia ainda não foi preenchido
  e a sequência de check-in for maior que zero, chega uma segunda notificação.
  Horário ajustável e desligável nos ajustes. Se o lembrete diário estiver marcado
  para depois do horário de resgate, o resgate não toca (minha decisão).
- Máximo de duas notificações de check-in por dia. Além delas, só disparam
  notificações criadas explicitamente pelo usuário no Cérebro (lembretes recorrentes
  e avisos de datas importantes, seção 5.8).
- Todos os lembretes e avisos precisam continuar funcionando depois de reiniciar o
  celular, de mudar a hora ou o fuso, e depois de uma atualização do app.
- Precisão: deve tocar no minuto escolhido ou muito perto dele. **Decisão**:
  usa alarme exato (`setExactAndAllowWhileIdle`) com `SCHEDULE_EXACT_ALARM`
  quando o usuário permitir; caso a permissão esteja negada (padrão no Android
  14+), cai para alarme inexato (`setAndAllowWhileIdle`), que o Android pode
  atrasar alguns minutos para economizar bateria, e a tela de Ajustes mostra um
  aviso com atalho para liberar alarmes exatos.

### 5.8 Segundo cérebro
Seção dedicada para guardar informações pessoais e organizar o dia a dia, tudo
100% offline e integrado aos dias quando criado ou concluído.

**Organização da tela Cérebro** (minha decisão):
- **Busca global offline** no topo: pesquisa em títulos, textos, descrições, URLs,
  tags, itens de listas e nomes de pessoas.
- **Abas/chips horizontais** logo abaixo da busca:
  `Tudo` · `Lembretes` · `Tarefas` · `Notas` · `Links` · `Listas` · `Ver e ler` · `Acertos`
- `Tudo` mostra o feed cronológico agrupado por dia (mais recentes primeiro) com
  notas, links e registros de conclusões recentes.
- **Tags** (minha decisão): um único conjunto compartilhado entre Notas, Links,
  Tarefas e "Ver e ler". O mockup v1 mostrava tags no "resumo do dia"; isso ficou
  de fora.

#### 5.8.1 Notas (com foto) (usuário)
- Título opcional + corpo em texto simples (quebras de linha; URLs clicáveis) +
  tags opcionais + dia lógico (padrão: hoje, editável na hora de salvar e depois).
- **Fotos anexadas** (usuário): anexar uma ou mais fotos da galeria ou da câmera
  (recibo, print, quadro de reunião). Salvas localmente no armazenamento interno do
  app, redimensionadas/comprimidas para não ocupar espaço à toa (minha decisão),
  visualizáveis em tela cheia com zoom, 100% offline. Remover a foto ou apagar a
  nota remove o arquivo local.

#### 5.8.2 Links (usuário)
- Endereço (URL) + descrição ("Por que salvar?") + título + tags + dia lógico.
- **Status "Para ler" / "Lido"** (proposta): todo link novo entra como "Para ler".
  Na aba Links, subfiltro `Para ler / Lidos / Todos` (padrão: `Para ler`) (minha decisão).
- **Título automático**: se houver internet ao salvar, o app tenta buscar o título
  da página (limite de poucos segundos). Sem internet ou se falhar, o título fica
  vazio e a lista mostra o domínio. O título sempre pode ser editado. Não há nova
  tentativa automática depois (minha decisão).
- **Compartilhar** (proposta): o app aparece no menu "Compartilhar" do Android para
  texto/links; abre a tela "Salvar link" já com o endereço preenchido (se o texto
  compartilhado tiver um URL no meio, extrai o URL).

#### 5.8.3 Lembretes recorrentes (usuário)
- Campos: título (ex.: "Pagar Rennan"), nota opcional, data, horário opcional e
  repetição: `uma vez` · `todo dia` · `toda semana` · `todo mês no dia X` · `todo ano` (proposta).
- **Meses mais curtos** (proposta): "todo dia 31" cai no último dia do mês em meses
  com menos dias (ex.: 28/29 em fevereiro, 30 em abril).
- **Notificação** (proposta): dispara no dia e horário marcados. Se não tiver horário,
  entra junto com o lembrete diário do check-in (e se o check-in já tiver sido feito,
  dispara um resumo só com os lembretes pendentes no mesmo horário) (minha decisão).
- **Marcar como feito** (proposta): grava o registro de conclusão ligado ao dia lógico
  em que foi marcado ("✓ Pagou Rennan" aparece na página do dia) e avança para a
  próxima ocorrência (ou encerra, se for `uma vez`). Também há opção de "Pular esta
  vez" para avançar sem marcar como feito (minha decisão).
- **Atrasados** (proposta): lembretes vencidos e não marcados continuam visíveis na
  tela Hoje ("atrasado 2d") e no topo da aba Lembretes até serem concluídos ou pulados.

#### 5.8.4 Datas importantes (usuário)
- Ficam dentro da aba `Lembretes` com alternância `Lembretes | Datas` (ou seção própria
  no topo) (minha decisão).
- Campos: título (ex.: "Aniversário da mãe"), dia e mês, ano opcional (quando
  informado, exibe quantos anos completa — ex.: "faz 58 anos") (minha decisão), nota
  opcional e aviso prévio configurável (ex.: no dia, 1, 3 ou 7 dias antes; padrão:
  3 dias antes e no dia) (minha decisão).
- Repete todo ano automaticamente (29/02 cai em 28/02 em anos não bissextos) (minha decisão).
- Lista ordenada pela próxima ocorrência com **contagem regressiva** ("em 5 dias",
  "amanhã", "hoje"). Aparece na tela Hoje quando entrar na janela de aviso prévio.

#### 5.8.5 Listas (usuário)
- Listas de itens marcáveis e **reaproveitáveis** (ex.: Mercado, Coisas para comprar,
  Mala de viagem).
- Campos: nome, emoji/cor opcional, opção de fixar no topo, e itens (texto + marcado).
- Itens marcados descem para uma seção "Marcados" recolhível no fim da lista, com
  botão **"Desmarcar todos"** para reutilizar a lista sem recriar os itens (minha decisão).

#### 5.8.6 Tarefas soltas (usuário)
- Tarefas sem data fixa ("trocar a lâmpada").
- Campos: título, nota opcional, marcação opcional de destaque/importante (minha decisão),
  tags opcionais.
- Separadas em **Pendentes** e **Concluídas**.
- **Ligadas ao dia**: ao marcar como concluída, registra o dia lógico da conclusão e
  aparece na página daquele dia ("✓ Trocar a lâmpada").

#### 5.8.7 Quero ver ou ler (usuário)
- Catálogo pessoal de filmes, séries, livros e lugares (mais categoria "Outro") (minha decisão).
- Campos: título, tipo (`Filme` · `Série` · `Livro` · `Lugar` · `Outro`), status
  (`Quero` · `Em andamento` · `Terminei`), nota/comentário opcional, avaliação opcional
  de 1 a 5 estrelas ao terminar (minha decisão) e tags opcionais.
- Filtros por status e tipo.
- **Ligado ao dia**: guarda o dia em que foi adicionado e, ao passar para `Terminei`,
  registra o dia lógico de conclusão (aparece na página do dia: "✓ Terminou: …").

#### 5.8.8 Quem deve a quem — "Acertos" (usuário)
- Controle simples de valores a receber e a pagar.
- Campos: direção (`Me devem` · `Eu devo`), nome da pessoa, valor em R$ (formato pt-BR
  com vírgula), descrição opcional ("almoço"), data (padrão: hoje).
- **Resumo no topo** (minha decisão): total a receber, total a pagar e saldo líquido
  agrupado por pessoa (ex.: "Rennan te deve R$ 50,00").
- **Marcar como pago**: quitação total do lançamento (minha decisão: sem pagamento
  parcial na v1 para manter simples), gravando o dia lógico em que foi pago. Tanto o
  registro quanto a quitação aparecem na página do respectivo dia ("✓ Rennan pagou
  R$ 50,00"), e o item vai para o histórico de quitados.

### 5.9 Telas de dias
- **Aba Dias**: calendário mensal (como o "Histórico" de `telas-v1.html`).
  Cor da célula = humor do dia (se a categoria Humor estiver ativa e respondida;
  senão, cinza neutro se o check-in foi feito, e vazio se não). Um ponto pequeno
  indica que **todos** os hábitos do dia foram cumpridos. Dias de pausa têm
  marcação própria. Dias com lembretes agendados ou datas importantes recebem um
  indicador discreto (minha decisão para essas regras).
- **Página do dia** (`telas-v2.html`): respostas do check-in, notas (com miniaturas
  das fotos) e links daquele dia, lembretes previstos ou concluídos nele, datas
  importantes do dia, tarefas concluídas, itens de "Ver e ler" terminados e acertos
  registrados ou quitados naquele dia. Botões para editar o check-in, marcar pausa e
  adicionar nota, link ou lembrete ao dia. Setas para o dia anterior e o próximo.

### 5.10 Tela Hoje
De cima para baixo (`telas-v2.html` + propostas):
1. Data e engrenagem.
2. Aviso de atualização disponível, quando houver (5.13).
3. Cartão do check-in: progresso, botão "Preencher agora" (ou "Concluído", com acesso para editar).
4. Aviso de dias anteriores não preenchidos (até 3 dias atrás), quando houver.
5. **"Para hoje"** (proposta): lembretes que vencem hoje ou estão atrasados (com
   checkbox direto para marcar como feito) e datas importantes de hoje ou dentro do
   aviso prévio (ex.: "Aniversário da mãe em 5 dias"). Não aparece quando estiver vazio.
6. Sequências: check-in + hábitos com sequência ativa (rolagem horizontal).
7. **"Neste dia"** (proposta): se existir registro de exatamente 1 mês ou 1 ano atrás,
   um cartão com o humor, o resumo e a quantidade de notas e links daquele dia;
   tocar abre a página do dia. Não aparece quando não houver nada.
8. "Salvo hoje": notas, links e conclusões do dia.

### 5.11 Progresso
(`telas-v2.html`, usuário pediu "streaks e coisas do tipo", nada complexo)
- Sequência atual de check-in e maior sequência.
- Faixa de humor dos últimos 30 dias (se Humor estiver ativa).
- Uma linha por hábito: últimos 14 dias como quadradinhos, sequência atual ou
  "N de M na semana" e recorde.

### 5.12 Widgets (usuário)
Ver `widgets-v1.html`. Quatro tipos; nos de categoria, o usuário escolhe a
categoria ao colocar o widget:

| Widget | Tamanho | O que faz |
|---|---|---|
| Check-in | 4×1 | Status do dia + sequência; botão abre o check-in |
| Contador | 2×2 | Para categorias de número: total do dia, progresso da meta, botões de passo rápido que somam sem abrir o app; tocar no total abre o app para corrigir |
| Sim ou não | 2×1 | Interruptor que marca/desmarca o hábito de hoje |
| Captura rápida | 2×1 | Botões "Nota" e "Link" que abrem as telas de criação |

- Os widgets atualizam na hora quando algo muda no app, e na virada do dia (4h).
- Um widget de categoria arquivada mostra um aviso e um jeito de reconfigurar.
- O que for marcado no widget conta para o dia lógico atual e aparece no check-in.

### 5.13 Atualização automática (usuário + proposta)
**Publicação**: criar uma tag `vX.Y.Z` no GitHub dispara um workflow do GitHub
Actions que compila o APK de release, assina com a chave guardada nos secrets do
repositório e cria um Release com o APK anexado e as notas da versão.
- A versão do app (nome e código) vem da tag.
- O usuário precisa guardar um backup da chave de assinatura fora do GitHub.

**No app**:
- Ao abrir o app, se a última verificação foi há mais de 24h e houver internet,
  consulta o último Release do repositório (configurado no build).
- Se a versão for mais nova, a tela Hoje mostra um aviso; tocar abre as novidades
  (o texto do Release) e o botão "Atualizar".
- "Atualizar" baixa o APK e abre o instalador do sistema. Na primeira vez, o Android
  pede para permitir que o app instale apps desconhecidos; o app explica isso antes.
- Nos ajustes: versão atual, botão "Verificar atualizações" e um campo opcional de
  **token do GitHub** (só necessário se o repositório for privado). O token fica
  guardado de forma criptografada e não entra no backup.
- Sem internet ou com erro, nada acontece além de uma mensagem na verificação manual.

### 5.14 Backup (proposta)
- Liga o **backup automático do Android** (dados do app salvos na conta Google do
  aparelho, gerenciado pelo sistema). Inclui o banco e as preferências; exclui o
  token do GitHub e as **fotos anexadas às notas** (minha decisão: o backup
  automático do Android tem limite rígido de 25 MB por app; excluir as fotos garante
  que o banco com hábitos, notas, lembretes e acertos nunca deixe de ser salvo).
  O construtor garante que o banco seja salvo de forma consistente.
- **Exportar/importar** (incluindo fotos) fica para depois da v1 (usuário: "não é prioridade").

### 5.15 Ajustes
Lembrete (horário, dias), lembrete de resgate (liga/desliga, horário), categorias
(ativar, criar, editar, arquivar, reordenar), tema (sistema / claro / escuro),
atualizações (5.13), sobre (versão).

### 5.16 Visual
- Direção visual dos mockups: fundo claro levemente lilás, tinta roxo-escuro, cores
  por humor (5 tons, do azul-acinzentado ao laranja), azul para água, verde para
  exercício. Tipografia: **Bricolage Grotesque** (títulos) e **Atkinson Hyperlegible**
  (texto), embutidas no app (offline).
- **Modo escuro** (proposta): segue o sistema por padrão, com opção manual. A paleta
  escura fica a cargo do construtor, mantendo a mesma identidade.
- Os mockups são referência de layout e tom, não especificação pixel a pixel.

## 6. Primeira versão vs. depois

**v1**: tudo da seção 5.

**Entrega** (usuário): o app só vai para o celular do usuário quando **toda a
seção 5 estiver pronta**. Até lá, nada é instalado com dados reais, então o esquema
do banco pode mudar livremente e a construção segue a ordem mais conveniente para
as funções. A primeira versão instalada é a `v1.0.0`, publicada pelo workflow de
release. Daí em diante, melhorias e correções chegam pelo atualizador, e os buracos
encontrados no uso viram novas versões.

**Depois da v1** (aprovado pelo usuário como próximas versões):
- Revisão da semana (resumo de domingo).
- Descobertas simples ("nos dias com exercício, seu humor médio foi…").
- Bloqueio com digital.
- Exportar / importar dados.

## 7. Requisitos de qualidade

- **Nenhuma atualização pode perder dados**: a partir da `v1.0.0`, toda mudança no
  esquema do banco vem com migração e teste de migração. O esquema da `v1.0.0` é o
  ponto de partida (exportado e versionado no repositório).
- Antes de publicar a `v1.0.0`, o atualizador precisa ser testado de ponta a ponta com
  um Release de teste (ex.: instalar uma `v0.9.0` e atualizar para uma `v0.9.1`), já
  que ele é o caminho de todas as melhorias seguintes.
- Regras de dia lógico, de sequência (5.3, 5.6) e de recorrência do Cérebro (5.8.3,
  5.8.4) cobertas por testes, incluindo virada às 4h, pausas, frequência semanal,
  dias específicos, dia 31 em meses curtos e 29/02 em anos não bissextos.
- Build de debug com identificador diferente, para conviver com a versão instalada
  de verdade sem misturar dados (minha decisão).

## 8. Deixado para o construtor

- Arquitetura interna, organização de pacotes, injeção de dependência.
- Estrutura exata das tabelas (respeitando os conceitos acima: categoria, valor por
  dia e categoria, estado do dia com concluído/pausa, nota e anexos de foto, link,
  tag, lembrete recorrente e histórico de conclusões, data importante, lista e itens,
  tarefa solta, item de "quero ver ou ler" e acerto/dívida).
- Versão mínima do Android (sugestão: 8.0 / API 26) e versão alvo (a mais recente).
- Mecanismo de agendamento dos lembretes (5.7), explicando a troca.
- Como buscar o título de um link e como baixar/instalar o APK.
- Paleta do modo escuro, ícone do app, animações.
- Formato das notas da versão no workflow de release.
