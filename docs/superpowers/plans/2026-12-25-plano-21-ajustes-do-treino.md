# Plano 21: ajustes do Treino antes da publicação

**Objetivo:** corrigir os problemas pequenos que as revisões do Treino deixaram anotados, antes de publicar a versão.
**Spec:** os mesmos documentos dos planos 15 a 20. Nada aqui muda o banco, as permissões nem as dependências.

## Restrições globais
- Offline: nenhum acesso novo à rede. Nenhuma mudança de schema do Room. Nenhuma dependência nova.
- Textos em pt-BR, em `strings.xml`. Reaproveite componentes e padrões existentes (`PendingAction`, `popOnce`, `workoutMinutes`).
- Um teste que falha antes da correção para cada item de comportamento. Se o item já não existir no código, diga isso no relatório com `arquivo:linha` e siga.
- Conserto pequeno e local: sem refatorar o que está em volta.
- As três tarefas rodam em paralelo. Só mexa nos arquivos da sua tarefa. `strings.xml` é comum às três: acrescente junto das chaves da sua tela e não reordene.
- Números de linha são aproximados.

Caminhos: `P/` = `app/src/main/java/com/personalorganizer/`, `S/` = `P/feature/training/session/`, `Q/` = `app/src/test/java/com/personalorganizer/`.

## Tarefa A: treino em andamento e app bloqueado
Commit: `fix: close the remaining gaps of the running workout`
Arquivos: `S/**`, `P/core/workout/**`, `P/core/lock/WorkoutPass.kt`, `P/ui/lock/**`, `P/ui/nav/AppDeepLink.kt` e seus testes; em `Q/ui/nav/AppNavTest.kt`, só o teste do item 8.

1. Desfazer uma remoção tira só a falha de REMOVAL daquela série; valores, confirmação e cronômetro que falharam continuam em "Tentar de novo". `hasPendingFinish` e `saveFailed` acompanham. (`S/SessionViewModel.kt:466-471`, `dropSuperseded` :977-979)
2. "Tentar de novo" com um Finalizar que falhou e uma remoção em espera grava a remoção e ainda repete o Finalizar. (:537-539; :447 `dropTerminalFailures()`)
3. "Parar" que falhou guarda o tempo medido: repetir grava esse tempo mesmo que outra série por tempo já tenha começado, sem parar a nova; e o alarme não grava o alvo por cima. (:341-367, `P/core/workout/WorkoutRunner.kt:59-69`, `RestTimerService.kt:68`)
4. Repetir um "Começar" que falhou não substitui um descanso em curso. (:328-339)
5. Adicionar série que grava e falha ao reler não duplica ao repetir. (:477-483)
6. Treino parado: `staleChoiceMade` volta a false quando o fim para num campo inválido, e descartar pelo diálogo também o marca. (:717-746)
7. A barra "próxima série" some sozinha depois de um tempo com o app aberto, com o mesmo prazo usado ao reabrir o app; se esse prazo não existir, 10 minutos.
8. `Q/ui/nav/AppNavTest.kt:902-933`: conferir os dois títulos do diálogo de descarte, como em `Q/MainActivityLockTest.kt:317-318`.
9. A rolagem do treino bloqueado volta inteira ao retornar da escolha de exercício (hoje ~203 de ~303 px); o teste exige a posição original, com folga de poucos px.
10. Erro do banco no passe mantém `leftSessionId`: quando a leitura volta, o treino de que a pessoa saiu não reaparece sobre o bloqueio. Enquanto houver erro, o lado seguro (bloqueado) continua valendo. (`WorkoutPass.kt:66,75-77`)
11. O pedido de descarte sobrevive à recriação da Activity: guardar também `discard` e `sessionId`. A confirmação continua obrigatória e só vale para aquele treino. (`AppDeepLink.kt:109`)
12. Autenticar durante a rotação não deixa `finishingSessionId` preso. (`LockedWorkoutHost.kt:165-206`, `SessionScreen.kt:284-292`)
13. O cronômetro não mostra "0 min" por um quadro ao abrir. (`SessionScreen.kt:1087-1102`)
14. KDoc de `stopTimedSet` volta para a função certa. (`WorkoutRunner.kt:59-61`)
15. `S/FinishDialogs.kt:42-141`: em paisagem e com fonte 2,0, todos os botões são alcançáveis por rolagem.

## Tarefa B: exercícios, montagem, histórico e fotos
Commit: `fix: stop losing edits and choices in the training screens`
Arquivos: `P/feature/training/**` fora de `session/`, `TrainingViewModel.kt`, `TrainingScreen.kt` e seus testes.

1. `ExerciseListViewModel.kt:73-85` (`swapInfo` no init): erro de leitura não derruba o app; mostra o erro já usado na tela. E falha ao adicionar depois de sair da tela fica registrada com `Log.e` (:185-243).
2. Histórico: girar a tela durante o prazo do Desfazer não confirma a exclusão (não gravar em `isChangingConfigurations`); depois de girar o Desfazer continua disponível. Sair de verdade continua gravando.
3. Editor de exercício: o que foi digitado volta se o Android encerrar o processo (`SavedStateHandle` ou o mecanismo já usado no app), e "Esconder" com edições não salvas pergunta antes de descartar. (`ExerciseEditorViewModel.kt:224-239`)
4. Folha do item do treino: fechar com mudanças não salvas pergunta antes de descartar, com o mesmo diálogo das outras telas. (`WorkoutItemSheet.kt:82`)
5. Fotos: escolher mais de 10 avisa "Só as 10 primeiras fotos foram adicionadas"; câmera que volta com sucesso e sem arquivo mostra o erro de foto já existente. (`ProgressPhotosViewModel.kt:113-116`)
6. Exportar no Histórico usa ícone de compartilhar/baixar, não seta para cima. (`HistoryScreen.kt:200-205`)
7. `TrainingViewModel.kt:230`: "Tentar de novo" sem efeito. Fazer repetir a ação ou não oferecer o botão.
8. `Q/feature/training/history/HistoryExportTest.kt`, fim de `cancelExport`: trocar a espera por `repeat(20) { Thread.sleep(25); composeRule.waitForIdle() }` e ver o teste falhar sem o `!written` de `HistoryViewModel.kt:119`. Relate a falha vista.
9. Testes do "Desfazer" em `TrainingScreenTest.kt` e `WorkoutBuilderScreenTest.kt`: prazo real de 5 s ou mais, saindo assim que a condição acontece.

## Tarefa C: fora do Treino
Commit: `fix: avoid duplicate dates and settle small restore, update and screenshot issues`
Arquivos: `ImportantDateEditorScreen.kt`, `P/data/backup/**`, `UpdateViewModel.kt`, `P/domain/workout/WorkoutFormat.kt`, `ReadmeScreenshots.kt` e seus testes.

1. Data importante: tela recriada (rotação) com a gravação em curso não cria a data duas vezes nem perde o resultado. Mover a gravação para um ViewModel, como nas outras telas do app. (`ImportantDateEditorScreen.kt:141,200-204,274`)
2. Restauração: se renomear READY para FAILED e a volta falharem juntos, criar FAILED e apagar READY, para o próximo início não repetir a mesma restauração. Nenhum dado atual é apagado. (`PendingRestore.kt`)
3. `UpdateViewModel.kt:94`: falha ao descartar uma restauração pendente não aparece como falha de download; mensagem própria e curta.
4. Duração curta escrita sempre como "30 s", com espaço (`WorkoutFormat.kt:32`), atualizando os testes que fixam o texto antigo. Não altere o formato do CSV exportado.
5. `ReadmeScreenshots.kt`, capturas 03, 06 e 13: esperar os dados aparecerem antes de capturar. Não regrave as imagens.
