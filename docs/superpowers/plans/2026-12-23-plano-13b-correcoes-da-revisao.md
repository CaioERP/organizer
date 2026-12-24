# Plano 13b: correções da revisão do Plano 13

Origem: revisão do intervalo `bf971dd..803a31c`. Todos os achados abaixo foram conferidos no código. Valem as restrições globais do Plano 13. TDD: o teste precisa falhar antes da correção. Um commit por tarefa. Sem mudança de schema do Room.

## Tarefa 1 (P1): conclusão dupla com a mesma chave

`ui/common/PendingAction.kt`. Um toque duplo chama `submit` duas vezes com a mesma chave: a primeira ação é gravada na hora e a segunda fica pendente. Em lembrete recorrente, `markDone` avança dois períodos, e Desfazer cancela só a segunda.

- `submit` ignora a chamada quando a chave já está escondida (pendente ou gravando). A verificação fica dentro do `lock`. A ação e o prazo originais permanecem.
- Testes na fila: mesma chave duas vezes grava uma vez; Desfazer depois disso não grava nada, mesmo avançando o relógio; depois de gravar ou desfazer, a chave volta a ser aceita.
- Testes em `TodayViewModelTest`: toque duplo em lembrete recorrente avança um só período e gera um só log. Em `secondCompletion_commitsTheFirstRightAway`, avançar o relógio depois do undo e provar que `b` nunca é gravado.

## Tarefa 2 (P2): apagar o número no check-in

`NumberQuestion.kt`, `CheckInScreen.kt`, `CheckInViewModel.kt`, `CheckInRepository.kt` e o DAO de respostas. Hoje, digitar 7 e apagar deixa o campo vazio com 7 gravado e "Próximo" ativo.

- Quando o texto deixa de ser um número válido, a resposta daquela categoria e daquele dia é removida (nova consulta de exclusão no DAO, com a mesma regra `canEditAnswers`). O texto digitado não muda sozinho.
- Gravações do check-in executam na ordem em que foram pedidas (por exemplo, com `Mutex`): digitar, apagar e digitar de novo rapidamente termina no último estado. A remoção vale para a categoria visível no momento do gesto.
- "Próximo" usa o mesmo critério de `DayState.answeredCount`: `skipped || value != null`, numa função única compartilhada, inclusive com `DayPageScreen` e o cálculo da primeira pergunta sem resposta.
- Testes: digitar e apagar remove a resposta e desabilita "Próximo"; digitar de novo grava o novo valor; Pular continua funcionando depois de apagar; `YesNo`, `Text`, `Choice` e `YesDetail` começam com "Próximo" desabilitado.

## Tarefa 3 (P2 e P3): calendários

- `MonthGrid.kt`: a pílula de hoje ganha borda de 1 dp em `paper`, dentro da pílula visível, para se destacar no tema escuro sobre `mood[3]` (hoje 1,56:1 entre `ink` e `mood[3]`). Estender `ColorContrastTest`: nos dois temas e em todos os humores, ou o preenchimento ou a borda da pílula tem pelo menos 3:1 contra a célula.
- `MonthGrid.kt`: dia com check-in e sem humor usa contorno `outline` em vez de `outlineVariant`. Seleção e pausa continuam com prioridade.
- `ProgressScreen.kt`: célula futura do `MoodCalendar` não expõe `contentDescription`. Teste que procura a descrição de um dia futuro e não encontra.

## Tarefa 4: verificação

`assembleDebug`, `testDebugUnitTest` e `lintDebug` (só os 3 erros `UseAppTint` já existentes). Regravar as capturas e olhar as que mudarem.

## Fora do escopo

Snackbar que some ao trocar de aba (a ação é gravada) e virada da meia-noite com a página do dia aberta.
