# Treino no Personal Organizer: desenho

Data: 2026-12-24. Status: aprovada pelo usuário em 2026-12-24.

Apresentação com telas de exemplo: https://claude.ai/artifact/Mqaw9o3yjDRgaZ7cUix5qa

Legenda: **(extra N)** é o número do extra na apresentação. **(escolha do agente)** marca o que não foi pedido nem discutido e pode ser mudado na revisão.

## 1. Intenção

Acompanhar o treino de academia dentro do app: montar os próprios treinos, registrar carga e repetições na hora, descansar com alarme, ver a última carga de cada exercício e acompanhar a evolução. Não há dias fixos de treino: ao chegar, a pessoa escolhe qual treino vai fazer.

O uso principal é em pé, na academia, com uma mão, entre séries, muitas vezes com fone e o celular no bolso.

Tudo entra na primeira versão, incluindo os extras.

## 2. Objetivos e limites

### Objetivos

- Começar um treino em até dois toques a partir da abertura do app.
- Registrar uma série repetida da vez anterior com um toque.
- Ver a última carga sem sair da tela do treino.
- O alarme de descanso tocar na hora certa com a tela apagada.
- Ver a evolução por exercício e nas medidas do corpo.

### Fora do escopo

- Social, compartilhamento, contas, sincronização.
- Relógios, sensores e Health Connect.
- Vídeos ou imagens de execução incluídos no app.
- Programas automáticos, periodização, "treinador" que decide o treino.
- Nutrição.
- Libras e milhas: só kg, cm e km.

### O que tornaria isso um fracasso mesmo funcionando

- Precisar digitar em toda série quando nada mudou.
- Perder um treino em andamento (app fechado, celular reiniciado, ligação).
- Alarme que não toca, ou toca atrasado, com o celular no bolso.
- Perder dados antigos ou invalidar backups já feitos.
- O bloqueio do app ficar mais fraco fora da tela do treino.
- Cobranças e notificações para "não perder o treino".

## 3. Restrições

Do projeto (`AGENTS.md`):

- 100% offline. Nenhuma dependência de rede nova.
- O app já foi publicado. Toda mudança de schema exige subir a versão do Room, `Migration` e teste de migração. Nunca `fallbackToDestructiveMigration`.
- Injeção manual em `AppContainer`. Compose, Room, Navigation Compose, Glance.
- `minSdk 26`, `targetSdk 37`.

Do código atual, que o treino precisa respeitar ou mudar:

- O banco está na versão 1 e esta é a primeira migração do app.
- `BackupService` recusa backup cuja versão de banco é diferente da atual e compara um `identityHash` fixo. Sem mudança, todos os backups existentes deixariam de ser aceitos.
- `BackupService` só inclui no ZIP as fotos citadas em `note_photos`. Mídia nova ficaria de fora.
- `BackupArchive` recusa entradas que não conhece e exige que `photoCount` bata com as entradas `photos/`. O limite de 2 GB só é conferido ao restaurar: hoje dá para gravar um backup que depois não volta.
- A pasta escolhida pelo usuário guarda 5 cópias do backup; o app guarda 3 internas.
- `PendingRestore` troca só a pasta `filesDir/photos`.
- `DataReset` no modo "registros" apaga todas as tabelas fora de `KEPT_TABLES` (`categories` e as do sistema) e, nos dois modos, todos os arquivos de `photos/`. Só cancela os alarmes dos lembretes.
- O backup automático do Android leva o banco, mas não os arquivos (só na transferência entre aparelhos, que hoje inclui `photos/`). O `FileProvider` só expõe `photos/` e `camera/`.
- O hábito "Exercício" só oferece 15, 30, 45 e 60 minutos, e responder um dia fora da janela do check-in lança erro.
- A tela de bloqueio é uma camada sobre a navegação, que continua montada por baixo.
- O app declara `SCHEDULE_EXACT_ALARM`, mas no Android 14+ ela não vem concedida, e o fallback atual (`setAndAllowWhileIdle`) pode atrasar minutos. Não há hoje nenhum serviço em primeiro plano, som de alarme ou vibração.
- O bloqueio do app trava depois de 60 s em segundo plano.
- O dia lógico vira às 4 h (`LogicalDay`) e a semana começa no domingo.
- A barra inferior já tem cinco abas.

## 4. Abordagens para o lugar do treino no app

| | Como é | Troca |
|---|---|---|
| **A. Aba própria, Ajustes sobe** | Hoje, Dias, Treino, Cérebro, Progresso. Ajustes vira ícone no topo do Hoje. | Um toque para chegar; Ajustes fica um pouco menos visível. |
| B. Cartão no Hoje | Barra não muda; o treino abre por um cartão. | Um toque a mais e uma área grande escondida atrás de um cartão. |
| C. Sexta aba | Nada muda de lugar. | Apertado e fora do padrão do Material (até cinco). |

**Escolhida: A**, pelo usuário. O treino é aberto em pé, na academia, e Ajustes quase não é usado.

## 5. Como funciona

### 5.1 Navegação

- A aba **Treino** entra no lugar de Ajustes, na barra inferior e no trilho de telas largas.
- Ajustes passa a ser um ícone no topo da tela Hoje, e vira uma tela empilhada com botão voltar.
- A aba Treino mostra: o treino em andamento (se houver), a lista dos treinos montados com o sugerido em destaque, "Treino avulso", e acessos a Exercícios, Histórico, Evolução da semana e Medidas.

### 5.2 Exercícios

- Lista pronta de cerca de 70 exercícios comuns, em pt-BR, por grupo muscular: peito, costas, ombros, bíceps, tríceps, quadríceps, posterior, glúteos, panturrilha, abdômen, cardio. Cada exercício tem um único grupo principal **(escolha do agente)**.
- O usuário cria, edita e apaga os próprios exercícios. Os da lista pronta podem ser editados e **escondidos**, não apagados, e uma atualização do app nunca os traz de volta à vista.
- Tipos: **carga e repetições**; **peso do corpo** (repetições, carga adicional opcional); **tempo** (prancha); **cardio** (tempo e distância opcional).
- Exercícios com carga têm um equipamento (barra, halter, máquina ou polia, outro) e um **passo de carga** editável, usado nos botões de mais e menos e na sugestão de subir. Padrão: 2,5 kg; halter, 2 kg **(escolha do agente)**.
- Cada exercício pode ter uma anotação fixa (extra 6), mostrada durante o treino.
- Cada exercício aceita uma mídia: um vídeo ou uma foto (gravados ou escolhidos do aparelho), ou um link `http`/`https` que abre fora do app. O app não busca título nem baixa nada do link.
- Vídeo: até 50 MB cada; acima disso é recusado com orientação para cortar. A gravação pelo app pede qualidade baixa e no máximo 30 s (nem todo app de câmera obedece). Sem recompressão **(escolha do agente)**.
- Mídias de exercício e fotos de progresso, somadas, têm teto de **1 GB**, para o backup continuar restaurável. O app mostra quanto está ocupado **(escolha do agente)**.
- Apagar um exercício que tem histórico o arquiva: some das listas e o histórico continua.
- A lista pronta precisa estar disponível depois de instalar, atualizar, restaurar um backup antigo e apagar tudo; versões futuras podem acrescentar exercícios sem duplicar.

### 5.3 Montar treinos

- Um treino tem nome e uma lista ordenada de exercícios.
- Por exercício: número de séries, faixa de repetições alvo (ex.: 8 a 10) ou tempo alvo, tempo de descanso (padrão 90 s), número de séries de aquecimento (extra 3).
- **Bi-set** (extra 4): dois exercícios vizinhos marcados para alternar, com um descanso depois do par.
- Reordenar, duplicar e apagar treinos.
- **Modelos prontos** (extra 17): ABC e corpo inteiro. Escolher um modelo cria cópias editáveis.
- Apagar ou editar um treino nunca altera o histórico.

### 5.4 Treino em andamento

- Só existe um em andamento por vez. Cada toque é salvo na hora, inclusive valores ajustados e ainda não confirmados, então ele sobrevive a fechar o app e reiniciar o celular. Um aviso para retomar aparece em Treino e em Hoje.
- Ao começar, o treino feito guarda uma cópia do alvo (séries, faixa de repetições, descanso, bi-set, aquecimento). Editar o treino montado depois não muda isso.
- **Treino avulso**: começa vazio e os exercícios são acrescentados na hora **(escolha do agente)**.
- Cada série vem preenchida com a mesma série da última vez em que o exercício foi feito, em qualquer treino (se havia menos séries, repete a última). Na primeira vez, a carga vem vazia e as repetições vêm com o alvo.
- "Última vez (data): …" fica visível em cada exercício.
- Um toque confirma a série, grava e inicia o descanso. No bi-set, só a confirmação que fecha o par inicia o descanso; séries de aquecimento não iniciam **(escolha do agente)**. Carga e repetições podem ser ajustadas com botões de mais e menos ou digitando. A carga é o número que a pessoa quiser anotar (por halter ou total); o app não converte.
- Dá para acrescentar ou remover séries, acrescentar exercícios e **trocar** um exercício (extra 5), com sugestões do mesmo grupo muscular. Essas mudanças valem só para aquele dia; o treino montado não muda **(escolha do agente)**.
- **Aquecimento** (extra 3): séries marcadas como tal ficam no histórico, mas não entram em recordes, volume, séries por músculo nem no preenchimento das séries de trabalho.
- **Tempo** (prancha): botão que faz a contagem regressiva do alvo, toca ao fim e grava o tempo cumprido (pode parar antes).
- **Cardio**: tempo e distância digitados, ou cronômetro.
- **Recorde** (extra 1): aviso assim que a série bate uma marca. Só vale quando já há histórico anterior.
- **Subir carga** (extra 2): se na última vez todas as séries de trabalho chegaram ao topo da faixa de repetições, sugere somar o passo de carga do exercício, aplicável com um toque. Nunca muda sozinho.
- **Calculadora de anilhas** (extra 7), em exercícios com barra: a partir da carga, mostra o que colocar de cada lado. Barra de 20 kg (ajustável) e anilhas de 25, 20, 15, 10, 5, 2,5 e 1,25 kg. Se não fechar exato, mostra o mais próximo.
- **Tela sempre ligada** (extra 8): opção, desligada por padrão, só durante o treino.
- Vídeo, foto ou link do exercício abrem a partir do nome dele.

### 5.5 Timer e alarme de descanso

- Contagem regressiva visível, com **+15 s** e **Pular**. Marcar outra série reinicia o timer.
- Toca **na hora** (atraso aceitável de até 2 s) com a tela apagada, o app em segundo plano ou removido dos recentes, sem exigir que a pessoa conceda o alarme exato.
- Durante o descanso, uma notificação mostra o tempo restante e permite pular ou somar 15 s. Depois de 30 min sem atividade, o app não deixa notificação na tela **(escolha do agente)**.
- A contagem da prancha usa o mesmo mecanismo.
- Aviso configurável: som, vibração ou os dois (padrão). É um aviso curto, não um despertador em repetição.
- O som sai por onde a música sai (fone, se houver), abaixando a música por um instante, e segue o volume de mídia. A vibração não depende do volume **(escolha do agente)**.
- A permissão de notificação é pedida ao começar o primeiro treino. Se negada, o alarme continua funcionando; o que se perde é a notificação com o tempo e os botões, e a tela explica isso.
- Permissões novas, se precisar, só as que o sistema concede sem perguntar.
- Condições técnicas para cumprir o prazo: o que mantém o timer precisa começar com o app aberto; a CPU precisa ficar acordada ou haver um alarme exato de reserva (como o app não é distribuído pela Play, `USE_EXACT_ALARM` é uma opção; se usada, conferir o fluxo atual dos lembretes); a vibração em segundo plano precisa ser declarada como alarme ou notificação.

### 5.6 Terminar e histórico

- **Finalizar** grava só as séries confirmadas. Se sobrarem séries sem confirmar, avisa quantas são e oferece "finalizar sem elas", "confirmar todas" ou voltar. Sem nenhuma confirmada, oferece descartar.
- **Resumo** (extra 9): duração, volume total (carga × repetições, sem aquecimento) e recordes do dia.
- **Descartar** pede confirmação.
- Treino esquecido aberto há mais de 4 h sem atividade: ao voltar, o app pergunta se finaliza (com o horário da última série), continua ou descarta **(escolha do agente)**.
- O treino pertence ao dia lógico em que começou.
- Histórico por data. Treinos salvos podem ser corrigidos (séries, data e horário) e apagados. Mudar a data serve para lançar um treino feito sem o celular **(escolha do agente)**.

### 5.7 Evolução

- Por exercício: recorde, gráfico e histórico das sessões com todas as séries.
  - Carga e repetições: maior carga por treino. Recorde é a maior carga; com a mesma carga, mais repetições.
  - Peso do corpo sem carga: mais repetições. Tempo: maior tempo. Cardio: maior distância e maior tempo.
- **Força máxima estimada** (extra 11): fórmula de Epley, `carga × (1 + reps/30)`, só para até 12 repetições, identificada como estimativa.
- **Séries por músculo na semana** (extra 10): séries de trabalho por grupo principal, semana começando no domingo.
- Isso fica na aba Treino. A aba Progresso continua só sobre hábitos **(escolha do agente)**.
- **Exportar histórico** (extra 18): CSV pelo seletor de arquivos, uma linha por série, separador `;`, vírgula decimal e UTF-8 com BOM, para abrir em planilha em pt-BR.

### 5.8 Medidas e fotos do corpo

- Medidas: peso, cintura, braço, peito e coxa. Todas opcionais, com data (padrão hoje), gráfico por medida, edição e exclusão.
- **Fotos de progresso** (extra 12): câmera ou galeria, agrupadas por data, com comparação lado a lado de duas.

### 5.9 Ligações com o resto do app

- **Check-in** (extra 13): ao finalizar, se o hábito "Exercício" do catálogo existe, está ativo, vale para aquele dia e o dia ainda pode ser editado pela regra do check-in, o dia é marcado como feito, com a opção "Academia" e a duração em minutos. Fora disso, nada acontece e não há erro (ex.: treino lançado com data antiga). A pergunta do check-in passa a mostrar o valor gravado mesmo que não seja 15, 30, 45 ou 60. Se o usuário já tinha respondido "sim", a resposta dele fica; "não", "pulado" e sem resposta viram "sim". Se a opção "Academia" não existe mais, marca sem opção. Apagar o treino depois não desmarca **(escolha do agente)**.
- **Dias** (extra 14): dia com treino ganha marcador no calendário, e a página do dia lista os treinos.
- **Próximo sugerido** (extra 15): o treino montado há mais tempo sem fazer; nunca feitos vêm primeiro.
- **Widget "Começar treino"** (extra 16): mostra o sugerido e abre o app na escolha do treino, ou retoma o que está em andamento.
- A aba Hoje mostra apenas o aviso de treino em andamento **(escolha do agente)**.

### 5.10 Bloqueio do app

Com o bloqueio ligado e um treino em andamento (atividade nas últimas 4 h), abrir o app ou tocar na notificação mostra a tela do treino sem pedir a digital. Vale só para essa tela e o que se faz dentro dela (marcar séries, timer, trocar ou acrescentar exercício, anilhas, mídia do exercício, finalizar e ver o resumo). Qualquer saída dali (voltar, outras abas, histórico, medidas, fotos, Ajustes) e **descartar** o treino pedem a digital. A miniatura nos recentes continua escondida, e na tela de bloqueio do aparelho a notificação mostra só a contagem.

Requisitos de segurança:

- A tela liberada não pode deixar aparecer o que está por baixo, nem pelo gesto de voltar preditivo, nem mexer em telas abertas (ex.: uma nota em edição).
- A liberação depende do estado do app (há treino em andamento), nunca de um dado vindo na `Intent`: a `MainActivity` é exportada.

Sem treino em andamento, o widget e a aba Treino pedem a digital como o resto; a meta de "dois toques" não conta a autenticação.

Estava na apresentação como proposta e não recebeu objeção.

## 6. Dados, atualização, backup e recomeçar

### Dados

O treino tem tabelas próprias. Não reaproveita `categories`/`entries`.

- Exercício: identificação de catálogo (se for dos prontos), nome, grupo, tipo, equipamento, passo de carga, anotação, descanso padrão, mídia ou link, arquivado.
- Treino montado e seus itens: ordem, séries, alvo, descanso, aquecimento, bi-set.
- Treino feito: referência ao treino montado (opcional) com o nome copiado, início, fim, dia lógico; e, por exercício, a cópia do alvo.
- Série: exercício, ordem, carga, repetições, segundos, distância, aquecimento, momento da confirmação (vazio até confirmar).
- Medida: dia, tipo, valor. Foto de progresso: dia, arquivo.

O histórico não pode mudar nem sumir quando um exercício ou treino montado é editado ou apagado.

### Atualização

Banco na versão 2, com `Migration` 1→2 que só acrescenta (nenhuma tabela atual muda), e teste de migração a partir do schema 1 exportado.

### Backup

- Backups da versão 1 continuam aceitos: a restauração valida o banco pela versão dele (versão e `identityHash` de cada uma) e o Room migra ao abrir. Um teste restaura um backup da versão 1 de ponta a ponta.
- Backups de versão mais nova continuam recusados.
- O app nunca grava um backup que ele mesmo não consiga restaurar; se passar do limite, avisa em vez de gravar.
- Com vídeos no backup, a pasta escolhida guarda 2 cópias em vez de 5, e o app guarda 1 interna em vez de 3 **(escolha do agente)**.
- A tela de backup avisa que o arquivo não é criptografado e inclui as fotos do corpo.

### Arquivos de mídia

Ficam em duas pastas próprias, separadas das fotos das notas: uma para mídias de exercício e outra para fotos de progresso. As duas precisam ser tratadas em todos estes pontos:

- incluir no ZIP, contar no manifesto e aceitar na extração, sem deixar de aceitar o formato atual;
- trocar na restauração (um backup sem elas deixa as pastas vazias, como hoje com as fotos);
- apagar em "Recomeçar" conforme o modo;
- incluir na transferência entre aparelhos (`data_extraction_rules.xml` e o teste dessas regras) e **não** no backup na nuvem do Android;
- expor no `FileProvider` o que precisar abrir fora do app.

Onde o banco citar um arquivo que não existe (ex.: restauração da nuvem), a tela mostra que a mídia não está no aparelho, sem falhar.

### Recomeçar do zero

- **Registros e fotos**: apaga treinos feitos, medidas e fotos de progresso. Mantém exercícios, treinos montados, anotações e mídias dos exercícios, como hoje mantém os hábitos **(escolha do agente)**. Exercícios próprios que tinham sido apagados (arquivados por causa do histórico) saem de vez.
- **Tudo**: apaga tudo, inclusive as duas pastas; a lista pronta de exercícios volta.
- Nos dois modos, e ao restaurar um backup, o treino em andamento, o timer e a notificação são encerrados.
- O texto da confirmação passa a citar o treino.

## 7. Ordem de construção e verificação

Sai tudo numa versão. Ordem:

1. Banco, migração e compatibilidade dos backups.
2. Exercícios e montagem dos treinos.
3. Treino em andamento, timer, alarme e bloqueio.
4. Histórico, evolução, recordes e resumo.
5. Tempo, cardio, medidas, fotos e vídeos.
6. Check-in, Dias, widget e exportação.

Cada etapa termina com `./gradlew assembleDebug testDebugUnitTest` passando. Telas novas seguem os padrões visuais atuais (tema claro e escuro, alvos de toque de 48 dp, TalkBack, fonte grande, telas largas) e ganham screenshots com Roborazzi como as existentes.

A etapa 1 precisa de infraestrutura de teste que ainda não existe: criar em teste um banco de uma versão antiga a partir do schema exportado, e adaptar `RoomSchemaHashTest` para mais de uma versão.

O alarme com a tela apagada só se confirma num aparelho real; isso é um passo manual antes de publicar, de preferência incluindo um aparelho que encerra apps agressivamente (Samsung ou Xiaomi).

Publicar (tag e release) depende de confirmação do usuário.

## 8. A critério de quem constrói

- Nomes de tabelas, classes, rotas e a divisão em arquivos.
- O mecanismo do timer e do alarme, desde que cumpra a 5.5.
- Biblioteca ou componente de gráfico e de reprodução de vídeo, sem dependência de rede.
- Nomes das pastas de mídia.
- A forma de popular a lista pronta.
- A lista exata de exercícios e o conteúdo dos modelos prontos.
- Desenho fino das telas, partindo da apresentação.
