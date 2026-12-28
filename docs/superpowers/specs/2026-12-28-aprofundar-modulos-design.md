# Aprofundar módulos: design

Origem: revisão de arquitetura de 2026-12-28 (8 pontos) e o pedido "bora ajeitar tudo". Dois dos pontos escondem
defeitos visíveis. O resto não muda o que a pessoa vê, salvo onde este documento diz.

Vocabulário: **módulo** é interface mais implementação; **profundo** é muito comportamento atrás de uma interface
pequena. O teste de um módulo novo fica na interface dele, e o teste antigo que cobria a cópia é substituído, não somado.

## Defeitos que a pessoa vê

1. **Notificação que sobra.** Concluir, pular ou apagar um lembrete dentro do app deixa na barra a notificação já
   exibida. Pela própria notificação ela some. Confirmado lendo o código; ainda não reproduzido em aparelho.
2. **Pessoas diferentes no Acerto.** Pelo Cérebro, as sugestões de pessoa vêm de acertos abertos e pagos; por Hoje, só
   dos abertos.
3. **Dia parado às 4 h.** Com a tela aberta na virada do dia lógico, Hoje, Cérebro, Progresso, Treino e Dias só mudam
   quando a pessoa sai e volta.
4. **Editor sem resposta a falha.** Lembrete, link, nota e categoria não tratam erro ao salvar (o app cai), e um toque
   duplo em Salvar na categoria cria duas.

## Decisões

### 1. Gravações do treino (plano 25)
O protocolo de gravação de `SessionViewModel` (fila sob `Mutex`, falhas guardadas por chave, quem substitui quem,
repetição, exclusão pendente antes de gravar, encerramento que espera) vira `WorkoutWrites`. A ViewModel fica com o
estado da tela e as regras do treino. As regras atuais de substituição e repetição **não mudam**.

### 2. Mudança de lembrete (plano 22)
`ReminderChanges` é o único lugar que conclui, pula, apaga ou salva um lembrete. Concluir, pular e apagar cancelam o
alarme, gravam, tiram a notificação e reagendam; salvar grava e reagenda. Nada disso pode ser cancelado no meio. Reagenda mesmo se a gravação falhar, para o alarme não
sumir. Editar só tira a notificação quando o próximo vencimento ou o horário mudou, e o vencimento só é recalculado se data, repetição ou horário mudarem. Apagar os dados do app também tira
as notificações de lembrete.

### 3. Captura rápida (plano 22)
As folhas de tarefa, lista, filme/série/livro e acerto, para criar e para editar, saem de Hoje e do Cérebro para
`CaptureSheets`, com um `CaptureState` e uma `CaptureViewModel`. As pessoas sugeridas vêm de abertos e pagos nas duas telas.

### 4. Desfazer (plano 23)
`PendingActionQueue` ganha `flushNow()`, que começa na própria chamada; todas as telas passam a usá-lo. A folga de 500 ms
vira o padrão da fila. Um efeito de tela único grava ao parar e ao sair. O Histórico continua sem gravar na rotação.

### 5. Ciclo do editor (plano 24)
`EditorCycle` guarda ocupado, erro e fechamento: uma gravação por vez, falha mostra a frase e mantém o que foi digitado,
sucesso fecha uma vez. Vale para lembrete, link, nota e categoria. Data importante e exercício já se comportam assim e
não são reescritos. Lembrete, link e nota também guardam o rascunho de texto se o processo morrer.

### 6. Leitura da série (plano 25)
`SetReading` transforma texto em `SetValues` para a sessão e para o editor do histórico. Diferença que fica: na sessão,
o tempo é ajustado para 5 s a 2 h; no histórico, 1 s a 2 h é aceito como está, para não alterar uma série antiga.

### 7. Dia lógico (plano 23)
`LogicalDay.observeToday()` emite o dia atual e os seguintes; `recheck()` força a conferência quando o app volta. A
espera é limitada a 1 min, porque o relógio das corrotinas para com o aparelho dormindo. Os padrões
`LocalDate.now()` das telas são removidos.

### 8. Montagem de teste (plano 22)
Uma regra JUnit monta `AppContainer`, banco, DataStore, relógio e lembretes de mentira. Os testes novos a usam. Os 79
arquivos existentes migram só quando forem tocados.

## Fora deste trabalho
Atualização dos widgets, tamanho do `AppNav.kt`, bloqueio do app e ordem de restauração/reset.

## Ordem
22 → 23 → 24 → 25, um por vez: os planos mexem em arquivos em comum. Cada um termina com o app funcionando e pode ser
publicado sozinho.
