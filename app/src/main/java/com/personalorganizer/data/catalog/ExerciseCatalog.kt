package com.personalorganizer.data.catalog

import com.personalorganizer.domain.workout.Equipment
import com.personalorganizer.domain.workout.Equipment.BARBELL
import com.personalorganizer.domain.workout.Equipment.DUMBBELL
import com.personalorganizer.domain.workout.Equipment.MACHINE
import com.personalorganizer.domain.workout.ExerciseType
import com.personalorganizer.domain.workout.ExerciseType.BODYWEIGHT
import com.personalorganizer.domain.workout.ExerciseType.LOAD_REPS
import com.personalorganizer.domain.workout.ExerciseType.TIME
import com.personalorganizer.domain.workout.MuscleGroup
import com.personalorganizer.domain.workout.MuscleGroup.ABS
import com.personalorganizer.domain.workout.MuscleGroup.BACK
import com.personalorganizer.domain.workout.MuscleGroup.BICEPS
import com.personalorganizer.domain.workout.MuscleGroup.CALVES
import com.personalorganizer.domain.workout.MuscleGroup.CHEST
import com.personalorganizer.domain.workout.MuscleGroup.GLUTES
import com.personalorganizer.domain.workout.MuscleGroup.HAMSTRINGS
import com.personalorganizer.domain.workout.MuscleGroup.QUADS
import com.personalorganizer.domain.workout.MuscleGroup.SHOULDERS
import com.personalorganizer.domain.workout.MuscleGroup.TRICEPS

data class ExerciseTemplate(
    val key: String,
    val name: String,
    val muscle: MuscleGroup,
    val type: ExerciseType,
    val equipment: Equipment? = null,
)

/** A lista pronta. A chave identifica o exercício no banco e não pode mudar. */
object ExerciseCatalog {
    val all: List<ExerciseTemplate> = listOf(
        // CHEST
        ExerciseTemplate("supino_reto", "Supino reto", CHEST, LOAD_REPS, BARBELL),
        ExerciseTemplate("supino_reto_halteres", "Supino reto com halteres", CHEST, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("supino_inclinado", "Supino inclinado", CHEST, LOAD_REPS, BARBELL),
        ExerciseTemplate("supino_inclinado_halteres", "Supino inclinado com halteres", CHEST, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("supino_declinado", "Supino declinado", CHEST, LOAD_REPS, BARBELL),
        ExerciseTemplate("crucifixo", "Crucifixo", CHEST, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("crossover", "Crossover", CHEST, LOAD_REPS, MACHINE),
        ExerciseTemplate("peck_deck", "Voador", CHEST, LOAD_REPS, MACHINE),
        ExerciseTemplate("supino_maquina", "Supino na máquina", CHEST, LOAD_REPS, MACHINE),
        ExerciseTemplate("flexao", "Flexão de braço", CHEST, BODYWEIGHT),
        // BACK
        ExerciseTemplate("puxada_frente", "Puxada pela frente", BACK, LOAD_REPS, MACHINE),
        ExerciseTemplate("puxada_triangulo", "Puxada com triângulo", BACK, LOAD_REPS, MACHINE),
        ExerciseTemplate("remada_curvada", "Remada curvada", BACK, LOAD_REPS, BARBELL),
        ExerciseTemplate("remada_baixa", "Remada baixa", BACK, LOAD_REPS, MACHINE),
        ExerciseTemplate("remada_unilateral", "Remada unilateral", BACK, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("remada_maquina", "Remada na máquina", BACK, LOAD_REPS, MACHINE),
        ExerciseTemplate("remada_cavalinho", "Remada cavalinho", BACK, LOAD_REPS, BARBELL),
        ExerciseTemplate("pulldown", "Pulldown", BACK, LOAD_REPS, MACHINE),
        ExerciseTemplate("barra_fixa", "Barra fixa", BACK, BODYWEIGHT),
        // SHOULDERS
        ExerciseTemplate("desenvolvimento_barra", "Desenvolvimento com barra", SHOULDERS, LOAD_REPS, BARBELL),
        ExerciseTemplate("desenvolvimento_halteres", "Desenvolvimento com halteres", SHOULDERS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("desenvolvimento_maquina", "Desenvolvimento na máquina", SHOULDERS, LOAD_REPS, MACHINE),
        ExerciseTemplate("elevacao_lateral", "Elevação lateral", SHOULDERS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("elevacao_lateral_polia", "Elevação lateral na polia", SHOULDERS, LOAD_REPS, MACHINE),
        ExerciseTemplate("elevacao_frontal", "Elevação frontal", SHOULDERS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("crucifixo_inverso", "Crucifixo inverso", SHOULDERS, LOAD_REPS, MACHINE),
        ExerciseTemplate("encolhimento", "Encolhimento", SHOULDERS, LOAD_REPS, DUMBBELL),
        // BICEPS
        ExerciseTemplate("rosca_direta", "Rosca direta", BICEPS, LOAD_REPS, BARBELL),
        ExerciseTemplate("rosca_alternada", "Rosca alternada", BICEPS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("rosca_martelo", "Rosca martelo", BICEPS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("rosca_scott", "Rosca Scott", BICEPS, LOAD_REPS, BARBELL),
        ExerciseTemplate("rosca_concentrada", "Rosca concentrada", BICEPS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("rosca_polia", "Rosca na polia", BICEPS, LOAD_REPS, MACHINE),
        // TRICEPS
        ExerciseTemplate("triceps_pulley", "Tríceps na polia", TRICEPS, LOAD_REPS, MACHINE),
        ExerciseTemplate("triceps_corda", "Tríceps com corda", TRICEPS, LOAD_REPS, MACHINE),
        ExerciseTemplate("triceps_testa", "Tríceps testa", TRICEPS, LOAD_REPS, BARBELL),
        ExerciseTemplate("triceps_frances", "Tríceps francês", TRICEPS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("supino_fechado", "Supino fechado", TRICEPS, LOAD_REPS, BARBELL),
        ExerciseTemplate("mergulho", "Mergulho nas paralelas", TRICEPS, BODYWEIGHT),
        // QUADS
        ExerciseTemplate("agachamento", "Agachamento livre", QUADS, LOAD_REPS, BARBELL),
        ExerciseTemplate("agachamento_smith", "Agachamento no Smith", QUADS, LOAD_REPS, MACHINE),
        ExerciseTemplate("hack", "Agachamento hack", QUADS, LOAD_REPS, MACHINE),
        ExerciseTemplate("leg_press", "Leg press", QUADS, LOAD_REPS, MACHINE),
        ExerciseTemplate("cadeira_extensora", "Cadeira extensora", QUADS, LOAD_REPS, MACHINE),
        ExerciseTemplate("afundo", "Afundo", QUADS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("bulgaro", "Agachamento búlgaro", QUADS, LOAD_REPS, DUMBBELL),
        ExerciseTemplate("goblet", "Agachamento goblet", QUADS, LOAD_REPS, DUMBBELL),
        // HAMSTRINGS
        ExerciseTemplate("mesa_flexora", "Mesa flexora", HAMSTRINGS, LOAD_REPS, MACHINE),
        ExerciseTemplate("cadeira_flexora", "Cadeira flexora", HAMSTRINGS, LOAD_REPS, MACHINE),
        ExerciseTemplate("stiff", "Stiff", HAMSTRINGS, LOAD_REPS, BARBELL),
        ExerciseTemplate("terra_romeno", "Levantamento terra romeno", HAMSTRINGS, LOAD_REPS, BARBELL),
        ExerciseTemplate("terra", "Levantamento terra", HAMSTRINGS, LOAD_REPS, BARBELL),
        // GLUTES
        ExerciseTemplate("elevacao_pelvica", "Elevação pélvica", GLUTES, LOAD_REPS, BARBELL),
        ExerciseTemplate("abdutora", "Cadeira abdutora", GLUTES, LOAD_REPS, MACHINE),
        ExerciseTemplate("adutora", "Cadeira adutora", GLUTES, LOAD_REPS, MACHINE),
        ExerciseTemplate("gluteo_polia", "Glúteo na polia", GLUTES, LOAD_REPS, MACHINE),
        ExerciseTemplate("gluteo_maquina", "Glúteo na máquina", GLUTES, LOAD_REPS, MACHINE),
        // CALVES
        ExerciseTemplate("panturrilha_pe", "Panturrilha em pé", CALVES, LOAD_REPS, MACHINE),
        ExerciseTemplate("panturrilha_sentado", "Panturrilha sentado", CALVES, LOAD_REPS, MACHINE),
        ExerciseTemplate("panturrilha_leg", "Panturrilha no leg press", CALVES, LOAD_REPS, MACHINE),
        // ABS
        ExerciseTemplate("abdominal", "Abdominal", ABS, BODYWEIGHT),
        ExerciseTemplate("abdominal_infra", "Elevação de pernas", ABS, BODYWEIGHT),
        ExerciseTemplate("abdominal_bicicleta", "Abdominal bicicleta", ABS, BODYWEIGHT),
        ExerciseTemplate("abdominal_polia", "Abdominal na polia", ABS, LOAD_REPS, MACHINE),
        ExerciseTemplate("abdominal_maquina", "Abdominal na máquina", ABS, LOAD_REPS, MACHINE),
        ExerciseTemplate("prancha", "Prancha", ABS, TIME),
        ExerciseTemplate("prancha_lateral", "Prancha lateral", ABS, TIME),
        // CARDIO
        ExerciseTemplate("esteira", "Esteira", MuscleGroup.CARDIO, ExerciseType.CARDIO),
        ExerciseTemplate("bicicleta", "Bicicleta ergométrica", MuscleGroup.CARDIO, ExerciseType.CARDIO),
        ExerciseTemplate("eliptico", "Elíptico", MuscleGroup.CARDIO, ExerciseType.CARDIO),
        ExerciseTemplate("escada", "Escada", MuscleGroup.CARDIO, ExerciseType.CARDIO),
        ExerciseTemplate("remo", "Remo ergométrico", MuscleGroup.CARDIO, ExerciseType.CARDIO),
        ExerciseTemplate("corda", "Pular corda", MuscleGroup.CARDIO, ExerciseType.CARDIO),
    )
}
