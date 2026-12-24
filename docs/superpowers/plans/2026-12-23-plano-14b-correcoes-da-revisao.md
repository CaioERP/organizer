# Plano 14b: correções da revisão do Plano 14

Origem: revisão do intervalo `803a31c..991c3be`, com os achados conferidos no código, mais um achado da conferência (largura do trilho). Valem as restrições globais do Plano 13. TDD: o teste precisa falhar antes da correção. Um commit por tarefa.

## Tarefa 0: pendências do Plano 13b

- **Dias futuros em Progresso:** a correção do 13b ficou invertida. A célula futura do `MoodCalendar` é invisível, mas expõe `contentDescription`, e o TalkBack para num espaço vazio. **Remover** a semântica dessas células (o espaço e a `testTag` ficam). O teste `moodCalendar_futureDayCellStillHasADescription` afirma o contrário do que se quer: trocar por um que prove que "26 de dezembro" não existe na árvore de semântica e que "22 de dezembro" (hoje) continua existindo.
- **Texto do número que volta sozinho:** em `NumberQuestion.kt`, o `LaunchedEffect(categoryId, currentValue?.value)` devolve um valor antigo ao campo quando a emissão do banco chega depois de o usuário já ter digitado ou apagado (digitar 75 rápido pode voltar a 7). Depois que o usuário edita o campo nesta pergunta, o texto local é a fonte da verdade; o valor do banco só preenche o campo antes da primeira edição. Botões de mais, menos e valores recentes continuam atualizando o texto. Testes com emissão atrasada depois de apagar e depois de digitar outro número.
- **Teste intermitente:** `AppNavTest.appNav_linkBeforeOnboarding_isIgnored` lê `consumed` logo após `waitForIdle()`, mas o consumo depende de leitura assíncrona das configurações. Investigar a causa; se for essa, esperar com `waitUntil` a condição, sem remover asserções, e aplicar o mesmo aos testes vizinhos com o mesmo padrão. Se for bug do app, corrigir o app.

## Tarefa 1: estado restaurado

- `ImportantDateEditorScreen.kt:77`: `saving` volta para `remember(id)`. Com `rememberSaveable`, recriar a tela no meio da gravação deixa "Salvar" desabilitado para sempre. Conferir se há outro estado transitório de gravação salvo assim.
- `TodayScreen.kt`: se `showUpdateSheet` estiver `true` e `availableUpdate` for `null`, voltar para `false`. Sem isso, depois da morte do processo a folha de atualização abre sozinha quando uma checagem terminar.
- `BrainScreen.kt`, `onEditWatch`: `tagsFor` é assíncrono, e a resposta tardia troca a folha que o usuário abriu nesse meio-tempo. Guardar o `Job`, cancelar o anterior ao editar outro item e ao abrir um item novo.
- Testes: restauração com `saving`; folha de atualização não reabre; em `BrainScreenTest`, texto digitado na folha de tarefa sobrevive quando `loaded` passa de `false` a `true` após a restauração, e um id que não existe mais fecha a folha depois da carga.

## Tarefa 2: rolagem do Cérebro

`BrainScreen.kt`: Tudo, Notas, Links e busca dividem a mesma `LazyColumn` e mantêm a rolagem ao trocar. Envolver esse ramo em `key(state.filter, isSearching)`. Não usar `LaunchedEffect` com `scrollToItem(0)`: ele perderia a posição ao voltar de uma nota.

Testes: rolar Tudo e trocar para Notas mostra o topo; a posição de Tudo sobrevive à restauração de estado. Acrescentar `selectableGroup()` à linha de filtros.

## Tarefa 3: telas largas

`AppNav.kt`:

- **Largura do trilho:** `Surface` tem `width(RAIL_WIDTH)` e o recuo é aplicado por dentro. Com recorte de câmera no lado inicial, sobram poucos dp para ícones e rótulos. O trilho deve medir `RAIL_WIDTH` mais o recuo inicial, com o fundo cobrindo o recuo.
- **Bordas laterais do conteúdo:** nenhuma tela trata recuo horizontal, e o app é edge-to-edge. Aplicar `systemBars` unido a `displayCutout`, só `Horizontal`, no contêiner do conteúdo; com o trilho visível, a borda inicial já foi consumida. A barra inferior também precisa respeitar esses lados. O visualizador de foto continua ocupando a tela toda.
- **Teclado:** `imePadding()` no conteúdo rolável do trilho, para alcançar todas as abas.
- **Foto:** o limite de 640 dp muda no `NavHost` inteiro durante a transição, e a nota salta de largura. Aplicar o limite por rota, num único auxiliar, sem repetir código em cada `composable` nem recriar o `NavHost`.
- Testes com insets injetados: largura do trilho com recuo inicial, conteúdo fora do recuo final, e a pilha preservada ao cruzar 600 dp (o teste existente continua passando).

## Tarefa 4: tema escuro

`Theme.kt`: em `DarkColors`, `surfaceDim = paper` e `surfaceBright = surfaceHigh`. Teste: nos dois temas, a luminância de `surfaceDim` é menor que a de `surfaceBright`. Incluir `scrim` em `noRoleFallsBackToMaterialBaseline` só se a asserção puder provar algo (o valor padrão do Material também é preto); senão, explicar no relatório.

## Tarefa 5: verificação

`assembleDebug`, `testDebugUnitTest` e `lintDebug` (só os 3 erros `UseAppTint` já existentes). Regravar as capturas e olhar as que mudarem.

## Fora do escopo

Chips de `YesDetailQuestion` continuam como `Role.RadioButton`: foi decisão do Plano 14, e o estado selecionado é anunciado.
