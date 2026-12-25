# Personal Organizer

Aplicativo Android 100% offline que combina check-in diário de hábitos por categoria, um segundo cérebro completo (notas com fotos, links, tarefas, lembretes recorrentes, datas importantes, listas reaproveitáveis, catálogo "Quero ver ou ler" e controle de "Acertos"), acompanhamento de sequências/progresso e widgets na tela inicial — com tudo conectado ao dia em que foi criado ou concluído.

## Funcionalidades

### Check-in e hábitos
- **Catálogo e categorias próprias**: ative hábitos prontos (como Água, Exercício, Sono, Alimentação, Humor) ou crie categorias personalizadas com emoji, cor e pergunta própria.
- **Tipos de resposta**: Sim/Não, Sim + detalhe (opção + duração/quantidade), Número (com meta e atalhos rápidos), Escala (1–5), Escolha única e Texto.
- **Frequências flexíveis**: diária, dias específicos da semana ou N vezes por semana.
- **Dia lógico e pausa**: permite responder ou corrigir hoje e os 3 dias anteriores e permite marcar um dia como pausa sem quebrar suas sequências.

### Dias e progresso
- **Calendário mensal (Dias)**: células coloridas pelo humor do dia, ponto indicador quando todos os hábitos foram cumpridos, marcação tracejada para dias de pausa, marcação de treinos feitos e marcadores discretos para lembretes e datas importantes.
- **Página do dia**: reúne as respostas do check-in e tudo o que foi salvo, concluído ou quitado naquele dia.
- **Progresso**: sequência atual e recorde de check-in, faixa de humor dos últimos 30 dias e histórico dos últimos 14 dias com sequência por hábito.

### Cérebro
- **Notas com fotos**: anotações por dia com múltiplas fotos armazenadas localmente e tags.
- **Links**: salvamento rápido (inclusive via menu Compartilhar do Android) com busca automática de título da página e filtro *Para ler / Lidos*.
- **Tarefas**: tarefas sem data fixa com destaque de prioridade e registro do dia em que foram concluídas.
- **Lembretes recorrentes e datas importantes**: repetições (*uma vez, todo dia, toda semana, todo mês, todo ano*), controle de atrasados e contagem regressiva para aniversários e datas anuais.
- **Listas reaproveitáveis**: listas com itens marcáveis, seção recolhível de marcados e botão *Desmarcar todos*.
- **Quero ver ou ler**: catálogo pessoal de filmes, séries, livros, lugares e outros, com status e avaliação por estrelas.
- **Acertos**: controle simples de valores *Me devem* e *Eu devo*, com saldo líquido agrupado por pessoa e histórico de quitados.
- **Busca unificada e captura rápida**: pesquise em todo o Cérebro e adicione qualquer item rapidamente pelo botão `+`.

### Treino
- **Montagem e modelos**: monte treinos com séries, repetições ou tempo, descanso, aquecimentos e bi-sets, ou comece a partir de modelos prontos.
- **Exercícios**: catálogo pronto (com opção de esconder o que não usa) e criação de exercícios próprios com tipo, equipamento e anotação.
- **Treino em andamento**: registre as séries com carga e repetições, tempo ou corrida, e acompanhe o descanso entre elas; o treino em andamento aparece na tela Hoje, oferece finalizá-lo no horário da última série se ficar parado por mais de 4 horas, marca automaticamente o hábito *Exercício* do check-in ao concluir e mostra duração, volume e recordes no resumo.
- **Histórico e evolução**: consulte treinos concluídos, corrija séries ou horários, exporte tudo para CSV e acompanhe séries por músculo na semana, recordes e gráficos por exercício.
- **Medidas e fotos do corpo**: registre peso e circunferências ao longo do tempo e guarde fotos de progresso privadas no aparelho, com comparação lado a lado.

### Lembretes e notificações
- **Lembrete diário**: horário e dias da semana configuráveis para o check-in.
- **Lembrete de resgate**: notificação extra se o check-in do dia estiver pendente e a sequência estiver em risco.
- **Notificações do Cérebro**: alarmes no horário definido para lembretes com hora marcada e resumo diário para lembretes sem horário e datas importantes dentro do aviso prévio.

### Widgets
- Widgets para a tela inicial com **Jetpack Glance**: resumo/atalho do check-in do dia, hábito Sim/Não, contador numérico com incrementos rápidos, captura rápida e widget de treino (que mostra o próximo treino sugerido, continua o treino em andamento ou abre a montagem quando não há treinos).

### Atualização automática pelo GitHub Releases
- Verificação diária opcional de novas versões publicadas no GitHub Releases, com banner de atualização disponível e instalação direta do APK assinado com a mesma chave (com suporte opcional a token para repositórios privados).

### Backup
- **Auto Backup do Android**: inclui banco de dados, preferências e DataStore (excluindo o arquivo de token seguro `datastore/secure.preferences_pb`).
- **Transferência entre dispositivos**: inclui também as fotos das notas (`files/photos/`) e as fotos do corpo (`files/progress_photos/`), enquanto o backup em nuvem mantém apenas os dados leves por causa do limite de 25 MB do Android.
- **Backup e restauração pelo app** (Ajustes > Backup): exporta tudo (hábitos, notas, treinos, medidas, fotos das notas e do corpo e ajustes) para um arquivo ZIP sem criptografia, restaura de um ZIP depois de validar o arquivo, e pode salvar um backup automático por semana numa pasta que você escolhe. O token do GitHub nunca entra no backup.

### Modo escuro
- Suporte a tema **Claro**, **Escuro** ou **Seguir o sistema**.

## Telas

| Hoje (claro) | Hoje (escuro) | Check-in | Dias | Página do dia |
| :---: | :---: | :---: | :---: | :---: |
| ![Hoje](docs/screenshots/01-hoje.png) | ![Hoje escuro](docs/screenshots/02-hoje-escuro.png) | ![Check-in](docs/screenshots/03-checkin.png) | ![Dias](docs/screenshots/04-dias.png) | ![Página do dia](docs/screenshots/05-pagina-do-dia.png) |

| Progresso | Cérebro | Lembretes | Acertos | Ajustes |
| :---: | :---: | :---: | :---: | :---: |
| ![Progresso](docs/screenshots/06-progresso.png) | ![Cérebro](docs/screenshots/07-cerebro.png) | ![Lembretes](docs/screenshots/08-lembretes.png) | ![Acertos](docs/screenshots/09-acertos.png) | ![Ajustes](docs/screenshots/10-ajustes.png) |

| Barra de navegação | Check-in (escuro) | Ajustes (escuro) |
| :---: | :---: | :---: |
| ![Hoje com a barra de navegação](docs/screenshots/11-hoje-nav.png) | ![Check-in escuro](docs/screenshots/13-checkin-escuro.png) | ![Ajustes escuro](docs/screenshots/19-ajustes-escuro.png) |

| Bloqueio do app | Tablet (menu lateral) |
| :---: | :---: |
| ![Tela de bloqueio](docs/screenshots/21-bloqueio.png) | ![Hoje em tablet](docs/screenshots/22-hoje-tablet.png) |

| Treino (claro) | Treino (escuro) | Montar treino | Exercícios | Editor de exercício |
| :---: | :---: | :---: | :---: | :---: |
| ![Treino](docs/screenshots/23-treino.png) | ![Treino escuro](docs/screenshots/24-treino-escuro.png) | ![Montar treino](docs/screenshots/26-montar-treino.png) | ![Exercícios](docs/screenshots/27-exercicios.png) | ![Editor de exercício](docs/screenshots/28-editor-exercicio.png) |

| Treino em andamento | Escuro | Fonte grande | Descanso | Prancha | Anilhas | Resumo |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| ![Treino em andamento](docs/screenshots/30-treino-andamento.png) | ![Treino em andamento escuro](docs/screenshots/31-treino-andamento-escuro.png) | ![Treino em andamento com fonte grande](docs/screenshots/32-treino-andamento-fonte-grande.png) | ![Descanso](docs/screenshots/33-descanso.png) | ![Prancha](docs/screenshots/34-prancha.png) | ![Anilhas](docs/screenshots/35-anilhas.png) | ![Resumo do treino](docs/screenshots/36-resumo.png) |

## Instalação

1. Baixe o APK na página da última [Release do GitHub](../../releases/latest).
2. Ao abrir o arquivo no Android, autorize a opção **"Instalar apps desconhecidos"** para o navegador ou gerenciador de arquivos.
3. Depois de instalado, o app verifica atualizações automaticamente uma vez por dia e permite baixar e instalar novas versões assinadas com a mesma chave.

## Privacidade

- Sem conta, sem servidor próprio e sem analytics ou telemetria.
- Todos os seus dados e fotos permanecem exclusivamente no dispositivo.
- **Bloqueio opcional do app** (Ajustes › Privacidade): pede a digital ou o PIN do aparelho ao abrir e depois de 1 minuto fora do app. Widgets e notificações continuam mostrando o conteúdo, e a miniatura em "recentes" fica em branco no Android 13 ou mais novo.
- Os únicos usos de rede são opcionais: verificação de novas versões no GitHub Releases e busca automática do título da página ao salvar um link.

## Desenvolvimento

### Requisitos
- JDK 21
- Android SDK (`minSdk 26`, `targetSdk 37`)

### Build e testes

```bash
./gradlew assembleDebug testDebugUnitTest
```

### Regenerar screenshots

Os testes de screenshot usam Roborazzi sobre Robolectric (sem necessidade de emulador) e ficam fora da execução padrão do `testDebugUnitTest`:

```bash
./gradlew recordRoborazziDebug -Pscreenshots
```

### Stack
- Kotlin + Coroutines
- Jetpack Compose (Material 3) + Navigation Compose
- Jetpack Glance (widgets)
- Room + DataStore Preferences
- Injeção de dependências manual (`AppContainer`)
- JUnit4 + Robolectric + Roborazzi

Para publicar novas versões assinadas via GitHub Actions, consulte [docs/release.md](docs/release.md).

## Licença

Distribuído sob a licença MIT. Veja o arquivo [LICENSE](LICENSE) para mais detalhes.
