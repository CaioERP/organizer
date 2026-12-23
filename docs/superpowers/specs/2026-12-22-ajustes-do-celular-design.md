# Ajustes do primeiro uso no celular (v0.9.1)

Feedback do dono depois de instalar a v0.9.0 num celular real. Aprovado na conversa de 2026-12-22.

## Intenção
O app "fica estranho visualmente" e atrapalha o uso diário. Corrigir o que incomoda antes de ir para a v1.0.0, e usar essa versão (v0.9.1) para testar o atualizador de ponta a ponta.

## O que muda
1. **Sem barra antiga no topo.** O manifest não declara tema, então o Android desenha a ActionBar com "Personal Organizer". Declarar um tema sem ActionBar (claro e escuro), com o fundo do app como `windowBackground`.
2. **Bordas da tela (insets).** O menu de baixo ficava sob os botões do sistema e a tela "sumia" com o teclado aberto. Cada tela cuida dos próprios insets: o `Scaffold` raiz não aplica insets de sistema ao conteúdo, o `NavHost` consome o padding da barra de baixo, a barra de baixo some com o teclado aberto e toda tela com campo de texto aplica `imePadding` uma única vez.
3. **Campo de texto opcional** sob as perguntas de sim/não de Alimentação ("Cardápio do dia"), Social ("Com quem?") e Gastos ("Com o quê?"). Aparece depois de responder sim ou não. O texto fica na própria resposta (`AnswerValue.YesNo.note`), sem mudar o schema do Room. Aparece na página do dia. Marcar sim/não pelo widget preserva o texto.
4. **Resumo do dia por último** no check-in e na página do dia, independente da ordem das categorias.
5. **Configurações viram a 5ª aba** ("Ajustes"); a engrenagem sai da tela Hoje e a seta de voltar some na aba.
6. **Seu nome:** campo opcional nas Configurações. Com nome, a tela Hoje mostra "Olá, <nome>" no lugar de "Hoje".
7. **Ícone do app:** ícone adaptativo (fundo índigo `#24213D`, anel laranja `#F2772E` e check branco `#FBFAFE`), com camada monocromática para ícones temáticos.

## Abordagens consideradas
- Nota da resposta: coluna nova em `entries` (exige migração v1→v2) **vs.** campo opcional no JSON da resposta. Escolhido o JSON: dados antigos continuam válidos, nenhuma migração, e a nota viaja junto com a resposta em backup e transferência.
- Quais categorias ganham o campo: flag configurável por categoria **vs.** por `catalogKey`. Escolhido `catalogKey`, como já é feito para "humor"; categorias personalizadas não ganham o campo (não pedido).
- Barra de navegação: corrigir inset por inset em cada tela **vs.** tema sem ActionBar mais insets centralizados. O tema é a causa provável dos três sintomas; os ajustes de insets evitam padding duplicado.

## Fora do escopo
Mudança de paleta e revisão visual ampla (vêm da revisão de design em `2026-12-22-revisao-de-design.md`, num lote separado). Nome no onboarding. Notas em categorias personalizadas.

## Limitação
Sem emulador: insets e teclado só são confirmados no celular do dono com a v0.9.1.
