# Auditoria de UX (Impeccable + Material 3), 2026-12-23

A identidade "caneta azul e marca-texto" fica como está: sem cor dinâmica, sem sombras, mesmas fontes. O trabalho é de contraste, clareza de estado e acessibilidade.

## Uso diário (Plano 13)
- **U1 Check-in:** a pergunta numérica vazia mostra "0" e "Próximo" avança sem gravar. Vazio precisa parecer vazio, e avançar exige resposta (ou "Pular").
- **U2 Voltar no check-in:** a seta volta uma pergunta, o Voltar do sistema sai da tela. Os dois devem fazer o mesmo.
- **U3 Contornos:** `line` como contorno de controle tem 1,18:1 a 1,50:1; o mínimo é 3:1. Divisores e cartões decorativos continuam suaves.
- **U4 Calendários:** "hoje" some sobre humor bom (mesmo amarelo); "Normal" e "sem registro" são quase iguais (1,15:1); o losango não tem legenda; dia futuro com lembrete não abre; o TalkBack só ouve o número do dia. O calendário de Progresso não tem legenda, dias da semana nem semântica.
- **U5 Hoje:** "Para hoje" vem antes de "Sua semana"; concluir lembrete tem Desfazer e a linha toda responde ao toque.
- **U6 Textos:** o humor 4 é "Bem" nas perguntas e "Bom" na legenda; o check-in parcial é "Continuar" em Hoje e "Responder" na página do dia.

## Estrutura (Plano 14)
- **E1 Tema:** `inverse*`, `errorContainer`, `surfaceTint`, `scrim` e `surfaceDim/Bright` caem no roxo padrão do Material.
- **E2 Leitor de tela:** títulos de tela sem `heading()`, troca de pergunta sem anúncio, escala sem papel/estado, chip "Mais" exposto como opção de rádio, busca sem rótulo depois de preenchida.
- **E3 Filtros:** o filtro escolhido em "Mais" fica cortado na borda.
- **E4 Rotação:** folhas e diálogos abertos, e o texto digitado neles, se perdem ao girar.
- **E5 Listas longas:** o Cérebro compõe a lista inteira dentro de um único `item {}`.
- **E6 Telas largas:** em tablet e paisagem o layout de celular só estica.
