package com.personalorganizer.data.catalog

data class WorkoutTemplateItem(
    val exerciseKey: String,
    val sets: Int,
    val repsMin: Int?,
    val repsMax: Int?,
    val seconds: Int? = null,
)

data class WorkoutTemplateDay(
    val name: String,
    val items: List<WorkoutTemplateItem>,
)

data class WorkoutTemplate(
    val key: String,
    val name: String,
    val days: List<WorkoutTemplateDay>,
)

object WorkoutTemplates {
    val all: List<WorkoutTemplate> = listOf(
        WorkoutTemplate(
            key = "abc",
            name = "ABC",
            days = listOf(
                WorkoutTemplateDay(
                    name = "Treino A: peito e tríceps",
                    items = listOf(
                        WorkoutTemplateItem("supino_reto", 4, 8, 10),
                        WorkoutTemplateItem("supino_inclinado_halteres", 3, 8, 12),
                        WorkoutTemplateItem("crossover", 3, 10, 15),
                        WorkoutTemplateItem("triceps_pulley", 3, 10, 12),
                        WorkoutTemplateItem("triceps_testa", 3, 10, 12),
                    ),
                ),
                WorkoutTemplateDay(
                    name = "Treino B: costas e bíceps",
                    items = listOf(
                        WorkoutTemplateItem("puxada_frente", 4, 8, 10),
                        WorkoutTemplateItem("remada_curvada", 3, 8, 12),
                        WorkoutTemplateItem("remada_baixa", 3, 10, 12),
                        WorkoutTemplateItem("rosca_direta", 3, 8, 12),
                        WorkoutTemplateItem("rosca_martelo", 3, 10, 12),
                    ),
                ),
                WorkoutTemplateDay(
                    name = "Treino C: pernas e ombros",
                    items = listOf(
                        WorkoutTemplateItem("agachamento", 4, 8, 10),
                        WorkoutTemplateItem("leg_press", 3, 10, 12),
                        WorkoutTemplateItem("mesa_flexora", 3, 10, 12),
                        WorkoutTemplateItem("panturrilha_pe", 4, 12, 15),
                        WorkoutTemplateItem("desenvolvimento_halteres", 3, 8, 12),
                        WorkoutTemplateItem("elevacao_lateral", 3, 12, 15),
                    ),
                ),
            ),
        ),
        WorkoutTemplate(
            key = "corpo_inteiro",
            name = "Corpo inteiro",
            days = listOf(
                WorkoutTemplateDay(
                    name = "Corpo inteiro",
                    items = listOf(
                        WorkoutTemplateItem("agachamento", 3, 8, 10),
                        WorkoutTemplateItem("supino_reto", 3, 8, 10),
                        WorkoutTemplateItem("remada_curvada", 3, 8, 10),
                        WorkoutTemplateItem("desenvolvimento_halteres", 3, 10, 12),
                        WorkoutTemplateItem("mesa_flexora", 3, 10, 12),
                        WorkoutTemplateItem("prancha", 3, null, null, seconds = 30),
                    ),
                ),
            ),
        ),
    )
}
