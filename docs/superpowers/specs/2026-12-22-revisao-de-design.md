# Revisão de design: Personal Organizer

Data: 2026-12-22. Base: as 10 capturas em `docs/screenshots/`, `ui/theme/*`, `ui/nav/AppNav.kt`, `feature/**`, `widget/**`.
Não entram aqui, por já estarem decididos: remover a ActionBar, insets edge-to-edge, IME, campo de texto opcional no check-in, "Resumo do dia" no fim, Ajustes como 5ª aba, "Olá, <nome>" e o ícone novo.

## 1. Resumo

O que funciona: a escolha das fontes (Bricolage Grotesque com Atkinson Hyperlegible) tem personalidade. O check-in com uma pergunta por tela é calmo e claro. A grade do mês como mapa de cores do humor é a melhor ideia visual do app, e o tema escuro tem uma base coerente (azul-violeta profundo, não preto puro).

Por que parece "estranho", em ordem de peso:
1. **A Bricolage está presa no tamanho óptico de cartaz.** O arquivo tem os eixos `opsz 12–96`, `wght 200–800` e `wdth 75–100`, e os padrões são `opsz 96` e `wght 800`. `Type.kt` só ajusta o peso, então os títulos de 14–16 sp saem com desenho de 96 pt (apertado, olho pequeno), e ainda recebem `letterSpacing` negativo. Por isso "Check-in do dia", "Para hoje" e "Salvo hoje" parecem espremidos.
2. **Os ícones são caracteres Unicode** (`⚙ ← ‹ › ✕ ⋮ ⋯ ✓ ⏭ +`) desenhados com a fonte do texto. Cada um sai com peso e tamanho diferentes, e em vários aparelhos `⚙` e `⏭` viram emoji colorido. Já a barra inferior usa ícones em Canvas. São três linguagens de ícone na mesma tela.
3. **O zero cortado da Atkinson** ("2Ø de dezembro", "R$ 5Ø,ØØ", "Ø9:ØØ") dá um ar de terminal a um diário pessoal.
4. **Quatro funções de cor competem:** o bloco azul-marinho do check-in, o FAB laranja, os chips com emoji e as cores das categorias (azul, verde, índigo). Não existe uma cor de ação única, e no escuro o cartão do check-in vira uma placa quase branca.
5. **Ritmo solto:** há 15 raios de canto diferentes e espaçamentos de 6, 7, 9, 10, 13, 14 e 18 dp. Nada se alinha a uma grade, e isso dá a sensação de algo montado aos poucos.

## 2. Problemas por tela

### Global (tema, tipografia, ícones)

| # | Sev. | Onde | Problema → mudança |
|---|---|---|---|
| G1 | alta | `ui/theme/Type.kt:14-25` | A Bricolage fica sempre em `opsz 96`/`wdth 100`. Crie duas famílias: `BricolageDisplay` (`FontVariation.Settings(weight(700), Setting("opsz", 32f))`) para ≥ 24 sp e `BricolageText` (`weight(650)`, `opsz 16f`) para 14–20 sp. Com o opsz certo, zere o `letterSpacing` dos títulos pequenos (`:59`) e use no máximo −0,3 sp no display (`:38,45,52`). |
| G2 | alta | `Type.kt:32` | Faltam os papéis `headlineSmall`, `titleLarge`, `displayMedium/Small` e `titleSmall`, que caem no padrão do Material (fonte do sistema). Exemplo visível: a data da Página do dia (`feature/days/DayPageScreen.kt:131`, captura 05) sai em Roboto. O mesmo vale para `SettingsScreen.kt:165` e `UpdateSheet.kt:144`. Defina os 15 papéis. |
| G3 | alta | 54 `fontSize =` soltos (ex.: `DayPageScreen.kt:100,115,138`, `DaysScreen.kt:107,121`, `TodayScreen.kt:266,567,673`) | Quase todos são glifos usados como ícone. Troque por `IconButton` de 48 dp com um `ImageVector` de um conjunto único (ver G4). Proíba `fontSize` fora de `Type.kt`, com exceção do emoji das categorias. |
| G4 | alta | Glifos em `TodayScreen.kt:266` (⚙), `:566,672` (⋮), `CheckInScreen.kt:114`, `DayPageScreen.kt:99-138`, `DaysScreen.kt:106,120`, `SettingsScreen.kt:164,394`, `CategoriesScreen.kt:109`, `NoteEditorScreen.kt:130,146`, `LinkEditorScreen.kt:97,113`, `BrainScreen.kt:328`, `RemindersList.kt:242`, `DaySections.kt:187,207` | Crie `ui/icons/OrganizerIcons.kt` com cerca de 22 `ImageVector` numa grade de 24 dp, traço de 1,75 dp, pontas e junções arredondadas (o mesmo DNA dos ícones da barra, `AppNav.kt:531-573`, que hoje têm 20 dp). Lista: voltar, fechar, anterior, próximo, mais, menu, ajustes, buscar, check, pular, nota, link, tarefa, lembrete, data, lista, ver/ler, acerto, chama, foto, editar, apagar. Não precisa de dependência nem de rede: os vetores ficam no próprio código. |
| G5 | alta | Atkinson Hyperlegible (todos os números) | O zero é cortado. Crie o papel `numeric` em Bricolage Text 600 com `fontFeatureSettings = "tnum"` e use-o em datas, horas, valores em R$, contagens e sequências. Mantenha a Atkinson no texto corrido. (Não verifiquei se a Atkinson Hyperlegible *Next* tem um zero sem corte; teste antes de trocar o arquivo.) |
| G6 | média | `Type.kt` + uso de `FontWeight.Medium` (`TodayScreen.kt:425`) | A Atkinson só tem Regular e Bold, então o Medium vira Regular ou um negrito sintético. Use somente 400 e 700 na Atkinson. |
| G7 | média | 15 raios em uso: 14 (32×), 16 (21×), 12, 18, 22, 13, 6, 10, 3, 9, 8, 4, 2, 999 e Circle | Reduza a três (ver §3) e centralize em `ui/theme/Shapes.kt` (`MaterialTheme.shapes`). |
| G8 | média | Espaçamentos em `dp` soltos (105× 8, 86× 14, 70× 10, 60× 6, 16× 7, 15× 13) | Adote a escala de 4 em 4 (§3) num objeto `Space`. Troque os 14 por 12 ou 16, os 10 por 8 ou 12 e os 6/7 por 4 ou 8. |
| G9 | média | `Color.kt:16` `flame #F2772E` como texto | Contraste de 2,7:1 sobre `paper`, reprovado. Aparece em "A pagar R$ 30,00" (captura 09), no "atrasado" de `TodayScreen.kt:432` e na contagem "hoje" (`:455`). `move #2E9E6E` como texto fica em 3,2:1. Separe a cor de preenchimento da cor de texto (§3). |
| G10 | média | `Color.kt:10` `soft #6F6B8A` sobre `wash #F2F0F8` | 4,4:1: o texto secundário dentro dos cartões de Ajustes fica abaixo de AA. Escureça para `#5B6072`. |
| G11 | média | `Theme.kt:31` (claro, `surface = paper`) vs `:56` (escuro, `surface = wash`) | No claro, os cartões e o fundo usam a mesma cor; no escuro, não. Por isso o claro depende de bordas e o escuro de cor. Use `surface` acima de `background` nos dois temas (§3). |
| G12 | média | Nenhuma animação nem `HapticFeedback` no projeto (o grep não acha nada) | Ver §3 "Movimento". Um app de hábito sem a recompensa de concluir parece morto. |
| G13 | baixa | Capturas sem a barra inferior e sem as barras do sistema | O teste mostra só o conteúdo, e por isso não pegou os problemas vistos no aparelho. Inclua no Roborazzi a tela com o scaffold completo, a escala de fonte em 1,3 e o escuro de cada tela. |

### Barra inferior (`ui/nav/AppNav.kt:487-528`)
- **alta**: alvo de toque de cerca de 44 × 50 dp por aba (`padding(horizontal = 12.dp, vertical = 4.dp)` em volta de um ícone de 20 dp e um rótulo de 11 sp). Com cinco abas, use `Modifier.weight(1f).heightIn(min = 64.dp)` para que cada aba seja um quinto da largura.
- **média**: a aba selecionada só muda a cor de `soft` para `ink` e o peso do rótulo. Acrescente um indicador: pílula de 56 × 32 dp atrás do ícone, na cor `realce` (§3), com animação de 200 ms. Ícone de 24 dp e rótulo de 12 sp.
- **média**: o fundo (`background`) com divisor de 1 dp funde a barra ao conteúdo rolável. Use `surface` sem divisor, ou mantenha o divisor só quando houver rolagem.

### Hoje (capturas 01/02, `feature/today/TodayScreen.kt`)
- **alta** (escuro, captura 02): o `PendingCheckInCard` (`:530`) usa `colorScheme.primary`, que no escuro é `#F2F0F8`. O resultado é uma placa clara de 340 dp num app escuro, o elemento mais claro da tela. No escuro, use `surfaceHigh` com botão `acao`.
- **alta**: hierarquia invertida. O cartão do check-in (bloco cheio), "Para hoje" (com borda), os chips (pílulas com borda) e "Salvo hoje" (lista sem borda) são quatro tratamentos diferentes um embaixo do outro. Proposta: check-in como único bloco cheio, "Para hoje" e "Salvo hoje" como seções sem borda com título `section`, e os chips viram uma única linha tocável, com o ícone de chama e "16 dias seguidos", que leva a Progresso.
- **média**: "Para hoje" (`:419`): o `Checkbox` reserva 48 dp e, somado ao `spacedBy(6.dp)`, começa 20 dp para dentro do título da seção (captura 01: caixa em x=138 e título em x=98). Use `Modifier.offset(x = (-12).dp)` ou um item com caixa de seleção própria, alinhando a caixa à margem.
- **média**: a fileira de chips de sequência (`:750`) corta o quarto chip na borda ("🏃" pela metade) sem nenhum sinal de rolagem, e repete 🔥/😴/🥗 que Progresso já mostra. Limite a 3 itens que cabem ou troque por uma única linha (acima).
- **média**: o ⚙ (`:266`) fica em 20 sp com 6 dp de padding, cerca de 36 dp de alvo. Com Ajustes indo para a aba, remova-o.
- **baixa**: o FAB laranja (`QuickAddFab`) é a única peça laranja da tela e chama mais atenção que o check-in. Ele deve usar `acao` (§3) com raio de 16 dp e 56 dp.
- **baixa**: os selos "N", "L", "✓" e "R$" (`feature/brain/DaySections.kt:~295-340`, `ItemBadge`) são iniciais enigmáticas, coloridas com 4 matizes. Troque pelos ícones de G4 sobre `surfaceHigh`, todos com a mesma cor de ícone (`tintaSuave`). O tipo do item é dito pela forma, não pela cor.

### Check-in (captura 03, `feature/checkin/**`)
- **alta**: a pergunta de número (`questions/NumberQuestion.kt:88`) mostra um campo de 1000 px com "0" de placeholder, a unidade "h" fora do campo e 70% de tela vazia. Proposta: número grande centralizado (`numeric` 56 sp), botões − e + de 56 dp ao lado (passo configurável: 0,5 h, 250 ml) e chips com respostas recentes ("6 h", "7 h", "8 h"). O teclado só aparece ao tocar no número.
- **média**: o "←" no topo (`CheckInScreen.kt:114`) sai em Bricolage 800 e parece um caractere, não um botão. Use o ícone voltar de G4 com 48 dp.
- **média**: "Pular" e "Próximo" têm pesos visuais muito diferentes e não estão centrados no mesmo eixo. "Pular" é texto `labelLarge` cinza. Use dois botões de 56 dp de altura, "Pular" com contorno e peso 1, "Próximo" cheio e peso 2.
- **baixa**: em `YesNoQuestion.kt:57`, o "Sim" tem emoji e o "Não" não, o que deixa os cartões assimétricos. Coloque emoji nos dois ou em nenhum (prefiro nenhum, com o emoji da categoria acima da pergunta).
- **baixa**: a barra de progresso e o "3 de 5" dizem a mesma coisa. Mantenha a barra e mova o "3 de 5" para a descrição de acessibilidade.

### Dias (captura 04, `feature/days/DaysScreen.kt`, `MonthGrid.kt`)
- **alta**: a legenda (`DaysScreen.kt:146-150`) mostra 3 das 5 cores de humor. O amarelo ("Bom", `mood[3]`) aparece em metade dos dias e não está na legenda, e o "Ruim" (`mood[1]`) também falta. Use uma escala de 5 cores contínua, de "Péssimo" a "Ótimo".
- **média**: o "Normal" (`#D9D5E8`) é quase igual a um dia vazio ou desabilitado. Ver a escala nova em §3.
- **média**: a metade de baixo da tela fica vazia. Use-a para o resumo do dia selecionado (humor, hábitos, 2 ou 3 itens salvos) e mostre a página inteira só ao tocar de novo.
- **média**: as setas "‹ ›" (`:106,120`) são glifos de 26 sp. Use `IconButton` de 48 dp.
- **baixa**: o número do dia em 11 sp (`MonthGrid.kt:277`) fica abaixo do mínimo. Use 13 sp em `numeric`.

### Página do dia (captura 05, `DayPageScreen.kt`)
- **alta**: a data sai em Roboto (G2) e a navegação são três glifos de alturas diferentes ("←" de 22 sp e "‹ ›" de 28 sp). Use uma barra de 64 dp com o ícone voltar e o título "Domingo, 20 de dezembro" em `title`, e coloque anterior e próximo como `IconButton`s à direita.
- **média**: os itens do dia aparecem em 3 formatos: notas e links como `BrainItemRow` com selo, tarefas como "✓ texto" em negrito (`DaySections.kt:187`) e acertos como texto solto "Ana: R$ 50,00 (Almoço)". Use o mesmo item de lista para todos.
- **média**: "Preencher" está à direita, mas termina 37 px antes da margem (padding interno do `TextButton`). Alinhe com `contentPadding` horizontal de 0 ou com um `Modifier.offset`.
- **baixa**: as peças com "—" para hábito sem resposta pesam o mesmo que as respondidas. Mostre as sem resposta com o texto "sem resposta" em `tintaSuave` e sem fundo.
- **baixa**: há dois botões de contorno de largura total ("Marcar como pausa" e "Adicionar a este dia"). Mova "Pausar este dia" para o menu ⋮ e deixe "Adicionar a este dia" como o único botão.

### Progresso (captura 06, `feature/progress/ProgressScreen.kt`)
- **média**: os dois cartões de número têm pesos diferentes (🔥 de 48 dp num, nada no outro). Use um único bloco: "16 dias seguidos" grande e "recorde: 16" pequeno embaixo.
- **média**: a faixa de humor tem 30 barras de cerca de 30 × 50 px, e a metade esquerda é cinza (sem dado), sem eixo nem datas. Use um calendário em miniatura de 5 semanas, coerente com a tela Dias, com "nov" e "dez" marcados.
- **média**: cada hábito usa uma cor saturada de categoria (azul, verde, índigo) em blocos grandes. Use a mesma cor `acao` para "feito" e `linha` para "não feito". A cor da categoria aparece só num ponto de 8 dp ao lado do nome.
- **baixa**: o rótulo "recorde 2" em negrito cinza ao lado de "🔥 2": padronize o formato da linha.

### Cérebro (capturas 07/08/09, `feature/brain/**`)
- **alta**: os chips dos dois níveis (filtro de tipo e sub-aba "Lembretes/Datas", `RemindersList.kt:61`) usam o mesmo estilo, e na captura 08 há dois "Lembretes" selecionados um embaixo do outro. Para o segundo nível, use abas de texto sublinhadas de 40 dp, ou um controle segmentado de 2 opções com raio 8.
- **média**: são 8 chips em rolagem horizontal, cortados no meio de "Li". Ou acrescente um fade de 24 dp na borda direita, ou ponha "Tudo · Lembretes · Tarefas · Notas" visíveis e um chip "Mais ▾" para os demais.
- **média**: o campo de busca tem 56 dp+, fundo `wash` e nenhum ícone de lupa. Use 48 dp, ícone buscar e raio 16.
- **média** (Acertos, captura 09): o saldo por pessoa ("Ana te deve R$ 50,00") repete, linha por linha, o que "Em aberto" mostra logo abaixo. Agrupe por pessoa (nome, saldo, quantidade de itens) e mostre os itens ao expandir. "Marcar como pago" em `TextButton` negrito ocupa 40% da linha: use um ícone de check de 48 dp com rótulo de acessibilidade, ou deslizar para quitar com Desfazer.
- **baixa** (Lembretes): metadados como "20/12/2026 · 09:00 · Toda semana" (`RemindersList.kt:226`). Formate como "Hoje, 9h" ou "Dom, 20 dez, 9h" e ponha a recorrência como ícone. O `Checkbox` também entra 20 dp além da margem (ver Hoje). O "⋯" (`:242`) é glifo.

### Ajustes (captura 10, `feature/settings/SettingsScreen.kt`)
- **média**: os dias da semana são círculos de 36 dp (`:248`), abaixo dos 48 dp de alvo, e todos cheios de azul-marinho, muito pesados. Use 40 dp visíveis dentro de 48 dp de alvo: selecionado em `acao` suave com texto `acao`, não selecionado com contorno.
- **média**: os horários "21:00" e "22:30" em Bricolage 800 à direita não parecem tocáveis. Ponha o horário num chip com raio 8, fundo `surfaceHigh` e ícone de relógio, e deixe a linha inteira clicável.
- **média**: cartão dentro de cartão com botões de contorno dentro, mais um campo de token do GitHub e um "Salvar" cinza desabilitado na tela principal. Use linhas de lista de 56 dp e leve token e versão para uma seção "Avançado" recolhida.
- **baixa**: o texto diz "Ajustes" no título e "Configurações" na captura e no README. Fique com **Ajustes** (curto, cabe na aba).
- **baixa**: "Lembrete de resgate" é jargão. Use "Segundo aviso", com a descrição "Se o dia ainda estiver vazio, aviso de novo às 22:30."

### Widgets (`widget/**`; não há capturas, avaliei pelo código)
- **média**: o raio é fixo em 24 dp (`WidgetTheme.kt:~104`), mas no Android 12+ o launcher define o raio. Use `GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)` e `appWidgetBackground()`, com fallback de 16 dp.
- **média**: os rótulos têm 11 sp (`CheckInWidget.kt:94,126`, `YesNoWidget.kt:89`, `CounterWidget.kt:116,141,147`, `QuickCaptureWidget.kt:74`). Use 12 sp no mínimo, e 13 sp no texto principal.
- **média**: o Glance não carrega a Bricolage, então os widgets saem com a fonte do sistema. Aceite isso e compense com números grandes (24–32 sp, peso Bold) e a mesma cor `acao`, e com as mesmas formas de ícone (G4, como drawable).
- **baixa**: faltam `previewLayout`/`previewImage` nos XML dos provedores, e o seletor de widgets do launcher mostra um retângulo genérico. Gere as prévias a partir dos layouts Glance.

### Textos e estados vazios (`res/values/strings.xml`)
- **média**: os estados vazios repetem a fórmula "Nenhum(a) X por aqui ainda." (`:268,306,307,339`) sem dizer o que fazer. Use uma frase seguida de uma ação, por exemplo "Sem tarefas. Toque em + para anotar a primeira." e "Nenhuma data ainda. Aniversários aparecem aqui com contagem regressiva." Opcional: um desenho de traço com os ícones de G4 em 64 dp e `linha`.
- **baixa**: "Marcar como pausa" → "Pausar este dia". "Preencher" → "Responder". "recorde 2" → "Recorde: 2 dias".

## 3. Direção visual proposta: "caneta azul e marca-texto"

O conceito parte de uma agenda de papel brasileira: folha clara e neutra, tinta de caneta azul-anil para tudo que é ação e conteúdo seu, e marca-texto amarelo só para o que pede atenção hoje (o dia atual, a sequência, o que vence). Mantém o que já é bom (Bricolage, a base azul-violeta do escuro, a escala do humor) e tira o resto do ruído. Quase tudo é neutro; a cor tem papel fixo.

### Cores (6 papéis + 2 semânticas)

| Papel | Claro | Escuro | Uso |
|---|---|---|---|
| `papel` (background) | `#F5F6F8` | `#14161F` | Fundo das telas |
| `folha` (surface) | `#FFFFFF` | `#1D202B` | Cartões, campos, barra inferior, sheets |
| `folhaAlta` (surfaceHigh) | `#ECEEF3` | `#272B38` | Selos, chips não selecionados, cartão de check-in no escuro |
| `tinta` (onSurface) | `#1C2033` | `#ECEDF2` | Texto principal e ícones ativos |
| `tintaSuave` (onSurfaceVariant) | `#5B6072` (5,8:1) | `#A3A8B8` | Texto secundário, ícones inativos |
| `linha` (outline) | `#E2E4EA` | `#323646` | Divisores, contornos |
| `acao` (primary) | `#3B4CCA` (6,8:1 com branco) | `#8E9BFF` (texto `#14161F`) | Botão principal, FAB, aba ativa, hábito feito, links |
| `realce` (marca-texto) | `#FFD25A` | `#E9B949` | **Só como preenchimento**, nunca como texto: indicador da aba, dia de hoje, sequência, "vence hoje" |
| `positivo` (texto) | `#1B7F53` (5,0:1) | `#5CC98F` | "A receber", concluído |
| `alerta` (texto) | `#C2410C` (5,2:1) | `#FF8A5B` | "A pagar", atrasado |

- **Humor (5 passos, sequencial frio → quente):** claro `#5E5A9E` · `#9C9AC9` · `#D3D5DE` · `#FFD25A` · `#FF9F43`; escuro `#7B77C2` · `#9C9AC9` · `#4A4E5E` · `#E9B949` · `#F08A3C`. O "Normal" passa a ser cinza médio, diferente de "vazio" (que é `folha` com contorno `linha`). A legenda mostra os 5.
- **Cores de categoria:** mantenha as 8 de `Color.kt:30`, mas só em marcas pequenas (ponto de 8 dp, barra de 3 dp). Nunca em blocos grandes, botões ou fundos de tela.
- **Proibido:** emoji em elementos da interface (botões, chips de sistema, títulos). O emoji continua onde o usuário o escolheu: categorias e listas.

### Tipografia (sp; `opsz` igual ao tamanho, limitado entre 12 e 96)

| Papel | Fonte | Tamanho/altura de linha | Peso | Tracking |
|---|---|---|---|---|
| `display` (Olá, Caio; número da sequência) | Bricolage, opsz 36 | 34/40 | 700 | −0,3 |
| `headline` (título de tela) | Bricolage, opsz 26 | 26/32 | 700 | 0 |
| `title` (título de seção, topo da página do dia) | Bricolage, opsz 18 | 19/24 | 650 | 0 |
| `itemTitle` | Atkinson | 16/22 | 700 | 0 |
| `body` | Atkinson | 16/24 | 400 | 0 |
| `bodySecondary` | Atkinson | 14/20 | 400 | 0 |
| `label` (botões, chips, abas) | Atkinson | 14/18 (abas 12/16) | 700 | +0,1 |
| `numeric` / `numericLarge` | Bricolage, opsz 16 / 48, `tnum` | inline / 48–56 | 600 | 0 |

- O mínimo é 12 sp em todo lugar, inclusive nos widgets. Teste com escala de fonte 1,3: nada de `height()` fixo em contêiner com texto (ex.: `YesNoQuestion.kt:43`, 124 dp → `heightIn(min = 112.dp)`).
- Sentence case sempre. Nada de rótulos em caixa alta e nada de sequências de metadados com ponto do meio: escreva "Hoje, 9h, toda semana" ou use um ícone.

### Espaçamento, raios e elevação
- **Escala:** 4, 8, 12, 16, 24, 32, 48. Margem lateral de 20 dp (a atual, mantida). Entre seções, 32 dp. Do título da seção ao conteúdo, 12 dp. Entre itens de lista, 0 dp com 12 dp de padding vertical interno (item mínimo de 56 dp).
- **Raios (3 níveis + pílula):** `pequeno` 8 dp (tags, selos, chip de horário), `medio` 16 dp (cartões, campos, botões, FAB), `grande` 28 dp (topo dos sheets e o cartão do check-in). Pílula só para chips de filtro e o indicador da aba.
- **Elevação:** sem sombra. A separação vem da cor (`folha` sobre `papel`) **ou** de um contorno `linha` de 1 dp, nunca dos dois. Sheets usam `folha` com scrim de 32%. O único elemento com elevação de 3 dp é o FAB, e só quando rola por cima de conteúdo.
- **Botões:** primário cheio `acao`, secundário com contorno `linha`, terciário só texto `acao`. Altura de 48 dp, ou 56 dp nos CTAs de largura total.
- **Ícones:** um só conjunto (G4), 24 dp, traço de 1,75 dp, cor `tinta`/`tintaSuave`. O selo do tipo de item é um quadrado de 36 dp com raio 8 em `folhaAlta`.

### Movimento (3 durações: 120 / 220 / 320 ms, `EaseOutCubic` na entrada)
- Passos do check-in: `AnimatedContent` com deslize horizontal de 24 dp e fade, 220 ms, invertendo a direção ao voltar.
- Concluir algo (tarefa, lembrete, último passo do check-in): o check desenha o traço em 180 ms, a linha esmaece para `tintaSuave` e há `HapticFeedbackType.Confirm`.
- Sequência que aumenta: o número rola (`AnimatedContent` vertical) e um traço de `realce` passa por trás, 320 ms. Uma vez por dia, sem confete.
- Troca de aba: crossfade de 120 ms, com o indicador deslizando em 220 ms.
- Respeite `Settings.Global.ANIMATOR_DURATION_SCALE = 0`, já tratado pelo Compose.

## 4. Melhorias de UX além do visual (por valor)

| # | Melhoria | Esforço |
|---|---|---|
| 1 | Pergunta de número com − e +, passo por categoria e chips de valores recentes (ver Check-in) | P |
| 2 | Deslizar para concluir ou apagar em tarefas, lembretes e acertos, com snackbar "Desfazer" de 5 s | M |
| 3 | Tela final do check-in: resumo do dia mais a sequência animada mais "Adicionar uma nota ao dia" (encaixa com o "Resumo do dia" já planejado) | P |
| 4 | Dias: tocar num dia mostra o resumo na metade de baixo; tocar de novo abre a página | P |
| 5 | "Sua semana" aos domingos no Hoje: média do humor, hábitos cumpridos e o melhor dia, tudo calculado no aparelho | M |
| 6 | Acertos agrupados por pessoa, com "Quitar tudo de Ana" e total | P |
| 7 | Progresso: mapa mensal por hábito e a frase "Nos dias com exercício seu humor foi 1 ponto maior", com correlação local simples e sem rede | M |
| 8 | Busca do Cérebro com termo destacado, buscas recentes e filtro por tag | P |
| 9 | Pausar vários dias de uma vez (viagem, doença) sem quebrar a sequência | M |
| 10 | Widget de check-in com o próximo passo respondível direto na tela inicial (sim/não, + e −) | G |

## 5. Ordem sugerida de implementação (lotes pequenos, um PR cada)

1. **Tipografia** (G1, G2, G5, G6): `Type.kt` com as famílias opsz, os 15 papéis e `numeric`. É o lote com mais efeito por linha de código. Regravar as capturas.
2. **Ícones e alvos de toque** (G3, G4): `OrganizerIcons.kt`, troca de todos os glifos por `IconButton` de 48 dp e barra inferior com `weight(1f)`, indicador e 5 abas.
3. **Tokens** (G7–G11): `Color.kt` com os papéis da §3 e a separação texto/preenchimento, `Shapes.kt` e o objeto `Space`. Só a troca de valores, sem mexer em layout.
4. **Hoje** (incluindo o escuro): check-in como único bloco cheio, seções sem borda, alinhamento das caixas de seleção, FAB `acao`.
5. **Check-in**: pergunta de número com − e +, botões Pular/Próximo e transição animada.
6. **Dias e Página do dia**: legenda de 5 passos, escala nova do humor, barra superior e item de lista único.
7. **Cérebro**: hierarquia dos chips, busca, selos com ícone e Acertos por pessoa.
8. **Ajustes**: linhas de lista, chips de horário, dias de 48 dp e "Avançado".
9. **Movimento e háptico**.
10. **Widgets**: raio do sistema, 12 sp, prévias.
11. **Textos e estados vazios**. Por fim, regravar todas as capturas em claro, escuro e escala de fonte 1,3.
